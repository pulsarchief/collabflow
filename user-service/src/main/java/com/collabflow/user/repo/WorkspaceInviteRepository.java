package com.collabflow.user.repo;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import com.collabflow.user.model.WorkspaceInvite;

public interface WorkspaceInviteRepository extends JpaRepository<WorkspaceInvite, UUID> {

    Optional<WorkspaceInvite> findByTokenHash(String tokenHash);

    List<WorkspaceInvite> findByWorkspaceIdOrderByCreatedAtDesc(UUID workspaceId);

    @Modifying
    @Query("update WorkspaceInvite i set i.usedCount = i.usedCount + 1 "
            + "where i.id = :id and i.revokedAt is null and i.usedCount < i.maxUses and i.expiresAt > :now")
    int incrementUsedCountIfAvailable(UUID id, Instant now);
}
