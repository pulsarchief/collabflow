package com.collabflow.task.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.LongStream;

import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Pageable;

import com.collabflow.common.enums.ProjectRole;
import com.collabflow.common.enums.WorkspaceRole;
import com.collabflow.common.enums.WorkspaceStatus;
import com.collabflow.common.exception.BadRequestException;
import com.collabflow.common.exception.GoneException;
import com.collabflow.task.model.OutboxEvent;
import com.collabflow.task.model.Project;
import com.collabflow.task.model.WorkspaceMemberProjection;
import com.collabflow.task.model.WorkspaceMemberProjectionId;
import com.collabflow.task.repo.OutboxEventRepository;
import com.collabflow.task.service.ProjectAccessService.ProjectAccess;
import com.collabflow.task.service.ProjectAccessService.WorkspaceAccess;
import com.fasterxml.jackson.databind.ObjectMapper;

class ProjectEventReplayServiceTest {

    private final OutboxEventRepository outboxRepository = mock(OutboxEventRepository.class);
    private final ProjectAccessService projectAccessService = mock(ProjectAccessService.class);
    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
    private final ProjectEventReplayService service = new ProjectEventReplayService(
            outboxRepository, projectAccessService, objectMapper);

    private final UUID workspaceId = UUID.randomUUID();
    private final UUID projectId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();
    private final String token = "token";

    private ProjectAccess access(long latestSeq) {
        Project project = new Project();
        project.setId(projectId);
        project.setWorkspaceId(workspaceId);
        project.setCreatedAt(Instant.now());
        project.setEventSequence(latestSeq);
        var projection = new WorkspaceMemberProjection(
                new WorkspaceMemberProjectionId(workspaceId, userId),
                WorkspaceRole.WORKSPACE_MEMBER, WorkspaceStatus.ACTIVE, Instant.now());
        return new ProjectAccess(project, ProjectRole.PROJECT_VIEWER, new WorkspaceAccess(projection));
    }

    private void stubAccess(long latestSeq) {
        when(projectAccessService.resolveProject(eq(workspaceId), eq(projectId), eq(userId), eq(token)))
                .thenReturn(access(latestSeq));
    }

    private OutboxEvent row(long sequence) {
        OutboxEvent event = new OutboxEvent();
        event.setId(UUID.randomUUID());
        event.setWorkspaceId(workspaceId);
        event.setProjectId(projectId);
        event.setSequenceNumber(sequence);
        event.setEventType("CREATED");
        event.setPayload("{\"eventId\":\"e" + sequence + "\",\"type\":\"CREATED\","
                + "\"taskId\":\"t\",\"projectId\":\"" + projectId + "\",\"workspaceId\":\"" + workspaceId + "\","
                + "\"sequenceNumber\":" + sequence + ",\"status\":\"BACKLOG\"}");
        event.setCreatedAt(Instant.now());
        return event;
    }

    @Test
    void returnsEventsAfterSeqWithLatestAndHasMoreFalse() {
        stubAccess(5L);
        when(outboxRepository.findFirstByProjectIdOrderBySequenceNumberAsc(projectId))
                .thenReturn(Optional.of(row(1L)));
        when(outboxRepository
                .findByWorkspaceIdAndProjectIdAndSequenceNumberGreaterThanOrderBySequenceNumberAsc(
                        eq(workspaceId), eq(projectId), eq(2L), any(Pageable.class)))
                .thenReturn(List.of(row(3L), row(4L), row(5L)));

        var response = service.getEvents(workspaceId, projectId, userId, token, 2L);

        assertEquals(5L, response.getLatestSeq());
        assertFalse(response.isHasMore());
        assertEquals(List.of(3L, 4L, 5L),
                response.getEvents().stream().map(e -> e.getSequenceNumber()).toList());
    }

    @Test
    void afterSeqAtTipReturnsEmptyPage() {
        stubAccess(5L);
        when(outboxRepository
                .findByWorkspaceIdAndProjectIdAndSequenceNumberGreaterThanOrderBySequenceNumberAsc(
                        eq(workspaceId), eq(projectId), eq(5L), any(Pageable.class)))
                .thenReturn(List.of());

        var response = service.getEvents(workspaceId, projectId, userId, token, 5L);

        assertTrue(response.getEvents().isEmpty());
        assertEquals(5L, response.getLatestSeq());
        assertFalse(response.isHasMore());
    }

    @Test
    void rotatedRetentionGapReturns410() {
        stubAccess(10L);
        when(outboxRepository.findFirstByProjectIdOrderBySequenceNumberAsc(projectId))
                .thenReturn(Optional.of(row(8L)));

        assertThrows(GoneException.class,
                () -> service.getEvents(workspaceId, projectId, userId, token, 0L));
    }

    @Test
    void moreThanOnePageReportsHasMore() {
        stubAccess(201L);
        when(outboxRepository.findFirstByProjectIdOrderBySequenceNumberAsc(projectId))
                .thenReturn(Optional.of(row(1L)));
        List<OutboxEvent> rows = new ArrayList<>();
        LongStream.rangeClosed(1, 201).forEach(seq -> rows.add(row(seq)));
        when(outboxRepository
                .findByWorkspaceIdAndProjectIdAndSequenceNumberGreaterThanOrderBySequenceNumberAsc(
                        eq(workspaceId), eq(projectId), eq(0L), any(Pageable.class)))
                .thenReturn(rows);

        var response = service.getEvents(workspaceId, projectId, userId, token, 0L);

        assertEquals(200, response.getEvents().size());
        assertTrue(response.isHasMore());
        assertEquals(201L, response.getLatestSeq());
    }

    @Test
    void negativeAfterSeqIsBadRequest() {
        assertThrows(BadRequestException.class,
                () -> service.getEvents(workspaceId, projectId, userId, token, -1L));
        verify(projectAccessService, never()).resolveProject(any(), any(), any(), any());
    }
}
