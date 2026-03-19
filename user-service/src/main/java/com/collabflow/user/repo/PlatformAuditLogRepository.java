package com.collabflow.user.repo;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import com.collabflow.user.model.PlatformAuditLog;

public interface PlatformAuditLogRepository extends JpaRepository<PlatformAuditLog, UUID> {

    Page<PlatformAuditLog> findAllByOrderByCreatedAtDesc(Pageable pageable);

    Page<PlatformAuditLog> findByActorIdOrderByCreatedAtDesc(UUID actorId, Pageable pageable);

    Page<PlatformAuditLog> findByTargetTypeAndTargetIdOrderByCreatedAtDesc(String targetType, UUID targetId,
            Pageable pageable);

    Page<PlatformAuditLog> findByTargetTypeOrderByCreatedAtDesc(String targetType, Pageable pageable);
}
