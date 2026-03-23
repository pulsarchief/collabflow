package com.collabflow.task.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.collabflow.common.messaging.TaskEvents;
import com.collabflow.task.model.OutboxEvent;
import com.collabflow.task.repo.OutboxEventRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Component
@RequiredArgsConstructor
@Slf4j
public class OutboxPoller {

    private static final int RETENTION_DAYS = 7;

    private final OutboxEventRepository outboxRepository;
    private final StringRedisTemplate redisTemplate;

    @Scheduled(fixedDelay = 200L)
    @Transactional
    public void publishPending() {
        List<OutboxEvent> events = outboxRepository.findUnpublishedForUpdate();
        if (events.isEmpty()) {
            return;
        }
        Instant now = Instant.now();
        for (OutboxEvent event : events) {
            try {
                redisTemplate.convertAndSend(TaskEvents.CHANNEL, event.getPayload());
            } catch (Exception e) {
                log.error("Failed to publish outbox event {} (project {} seq {}): {}",
                        event.getId(), event.getProjectId(), event.getSequenceNumber(), e.toString());
                throw new IllegalStateException("Failed to publish outbox event " + event.getId(), e);
            }
            event.setPublishedAt(now);
        }
        log.debug("Published {} outbox events", events.size());
    }

    @Scheduled(fixedDelay = 3600000L, initialDelay = 3600000L)
    @Transactional
    public void cleanupPublished() {
        Instant cutoff = Instant.now().minus(RETENTION_DAYS, ChronoUnit.DAYS);
        outboxRepository.deletePublishedBefore(cutoff);
    }
}
