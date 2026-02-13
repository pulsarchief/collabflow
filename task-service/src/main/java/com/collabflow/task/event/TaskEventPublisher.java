package com.collabflow.task.event;

import java.util.concurrent.atomic.AtomicLong;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.collabflow.common.dto.TaskEvent;
import com.collabflow.common.messaging.TaskEvents;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Component
@RequiredArgsConstructor
@Slf4j
public class TaskEventPublisher {

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final AtomicLong failedPublishes = new AtomicLong();

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void publish(TaskEvent event) {
        try {
            redisTemplate.convertAndSend(TaskEvents.CHANNEL, objectMapper.writeValueAsString(event));
        } catch (Exception e) {
            long failures = failedPublishes.incrementAndGet();
            log.error("Redis publish failed for task {}, total failures: {}", event.getTaskId(), failures, e);
        }
    }

    public long getFailedPublishes() {
        return failedPublishes.get();
    }
}
