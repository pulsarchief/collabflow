package com.collabflow.task.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.collabflow.common.dto.EventsResponse;
import com.collabflow.common.dto.TaskEvent;
import com.collabflow.common.enums.ProjectRole;
import com.collabflow.common.exception.BadRequestException;
import com.collabflow.common.exception.GoneException;
import com.collabflow.task.repo.OutboxEventRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
@Slf4j
public class ProjectEventReplayService {

    private static final int PAGE_SIZE = 200;

    private final OutboxEventRepository outboxRepository;
    private final ProjectAccessService projectAccessService;
    private final ObjectMapper objectMapper;

    public EventsResponse getEvents(UUID workspaceId, UUID projectId, UUID userId, String token, Long afterSeq) {
        long after = afterSeq == null ? 0L : afterSeq;
        if (after < 0) {
            throw new BadRequestException("afterSeq must not be negative");
        }
        var access = projectAccessService.resolveProject(workspaceId, projectId, userId, token);
        ProjectAccessService.requireProjectRole(access, ProjectRole.PROJECT_VIEWER);

        long latestSeq = access.project().getEventSequence();
        if (after < latestSeq) {
            var firstRetained = outboxRepository.findFirstByProjectIdOrderBySequenceNumberAsc(projectId);
            if (firstRetained.isEmpty() || after < firstRetained.get().getSequenceNumber() - 1) {
                throw new GoneException("Requested events are older than the retention window; reload the board");
            }
        }

        var rows = outboxRepository
                .findByWorkspaceIdAndProjectIdAndSequenceNumberGreaterThanOrderBySequenceNumberAsc(
                        workspaceId, projectId, after, PageRequest.of(0, PAGE_SIZE + 1));
        boolean hasMore = rows.size() > PAGE_SIZE;
        var pageRows = hasMore ? rows.subList(0, PAGE_SIZE) : rows;

        List<TaskEvent> events = new ArrayList<>();
        for (var row : pageRows) {
            try {
                events.add(objectMapper.readValue(row.getPayload(), TaskEvent.class));
            } catch (Exception e) {
                log.warn("Skipping corrupt outbox payload {} (project {} seq {}): {}",
                        row.getId(), projectId, row.getSequenceNumber(), e.toString());
            }
        }
        return EventsResponse.builder()
                .events(events)
                .latestSeq(latestSeq)
                .hasMore(hasMore)
                .build();
    }
}
