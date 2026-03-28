package com.collabflow.task.service;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.redis.core.StringRedisTemplate;

import com.collabflow.common.messaging.TaskEvents;
import com.collabflow.task.model.OutboxEvent;
import com.collabflow.task.repo.OutboxEventRepository;

class OutboxPollerTest {

    private final OutboxEventRepository outboxRepository = mock(OutboxEventRepository.class);
    private final StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
    private final OutboxPoller poller = new OutboxPoller(outboxRepository, redisTemplate);

    private OutboxEvent event(long sequence) {
        OutboxEvent event = new OutboxEvent();
        event.setId(UUID.randomUUID());
        event.setWorkspaceId(UUID.randomUUID());
        event.setProjectId(UUID.randomUUID());
        event.setSequenceNumber(sequence);
        event.setEventType("CREATED");
        event.setPayload("{\"sequenceNumber\":" + sequence + "}");
        event.setCreatedAt(Instant.now());
        return event;
    }

    @Test
    void publishPendingPublishesAndStampsEachEvent() {
        OutboxEvent first = event(1L);
        OutboxEvent second = event(2L);
        when(outboxRepository.findUnpublishedForUpdate()).thenReturn(List.of(first, second));

        poller.publishPending();

        verify(redisTemplate, times(2)).convertAndSend(anyString(), anyString());
        verify(redisTemplate).convertAndSend(TaskEvents.CHANNEL, first.getPayload());
        assertNotNull(first.getPublishedAt());
        assertNotNull(second.getPublishedAt());
    }

    @Test
    void publishFailureAbortsBatchWithoutStamping() {
        OutboxEvent first = event(1L);
        OutboxEvent second = event(2L);
        when(outboxRepository.findUnpublishedForUpdate()).thenReturn(List.of(first, second));
        doThrow(new RuntimeException("redis down"))
                .when(redisTemplate).convertAndSend(anyString(), anyString());

        assertThrows(IllegalStateException.class, poller::publishPending);

        verify(redisTemplate, times(1)).convertAndSend(anyString(), anyString());
        assertNull(first.getPublishedAt());
        assertNull(second.getPublishedAt());
    }

    @Test
    void cleanupDeletesPublishedOlderThanRetentionWindow() {
        Instant before = Instant.now();

        poller.cleanupPublished();

        ArgumentCaptor<Instant> captor = ArgumentCaptor.forClass(Instant.class);
        verify(outboxRepository).deletePublishedBefore(captor.capture());
        Instant cutoff = captor.getValue();
        assertTrue(cutoff.isBefore(before.minusSeconds(6L * 24 * 3600)));
        assertTrue(cutoff.isAfter(before.minusSeconds(8L * 24 * 3600)));
    }
}
