package com.collabflow.user.event;

import java.util.concurrent.atomic.AtomicLong;

import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import com.collabflow.common.messaging.WorkspaceDeleted;
import com.collabflow.common.messaging.WorkspaceEvents;
import com.collabflow.common.messaging.WorkspaceMemberRemoved;
import com.collabflow.common.messaging.WorkspaceMemberUpserted;
import com.collabflow.common.messaging.WorkspaceStatusChanged;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Component
@RequiredArgsConstructor
@Slf4j
public class WorkspaceEventPublisher {

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;
    private final AtomicLong failedPublishes = new AtomicLong();

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void publish(WorkspaceMemberUpserted event) {
        send(event);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void publish(WorkspaceMemberRemoved event) {
        send(event);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void publish(WorkspaceStatusChanged event) {
        send(event);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void publish(WorkspaceDeleted event) {
        send(event);
    }

    private void send(Object event) {
        try {
            redisTemplate.convertAndSend(WorkspaceEvents.CHANNEL, objectMapper.writeValueAsString(event));
        } catch (Exception e) {
            long failures = failedPublishes.incrementAndGet();
            log.error("Redis publish failed for workspace event {}, total failures: {}", event, failures, e);
        }
    }

    public long getFailedPublishes() {
        return failedPublishes.get();
    }
}
