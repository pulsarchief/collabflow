package com.collabflow.task.repo;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import com.collabflow.task.model.OutboxEvent;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, UUID> {

    @Query(value = "SELECT * FROM outbox_events WHERE published_at IS NULL "
            + "ORDER BY created_at ASC, sequence_number ASC LIMIT 50 FOR UPDATE SKIP LOCKED",
            nativeQuery = true)
    List<OutboxEvent> findUnpublishedForUpdate();

    List<OutboxEvent> findByWorkspaceIdAndProjectIdAndSequenceNumberGreaterThanOrderBySequenceNumberAsc(
            UUID workspaceId, UUID projectId, long afterSeq, Pageable pageable);

    Optional<OutboxEvent> findFirstByProjectIdOrderBySequenceNumberAsc(UUID projectId);

    List<OutboxEvent> findByProjectIdOrderBySequenceNumberAsc(UUID projectId);

    @Modifying
    @Query("delete from OutboxEvent o where o.publishedAt is not null and o.publishedAt < :cutoff")
    void deletePublishedBefore(Instant cutoff);
}
