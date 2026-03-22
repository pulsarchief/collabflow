package com.collabflow.task.service;

import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.NoResultException;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Component;

/**
 * Allocates the next per-project event sequence inside the caller's transaction.
 * The atomic UPDATE locks the project row until commit, so concurrent task
 * transactions on the same project serialize briefly instead of failing, and a
 * rollback also rolls back the increment (no burned sequence numbers).
 */
@Component
public class ProjectEventSequenceAllocator {

    @PersistenceContext
    private EntityManager entityManager;

    public Optional<Long> allocate(UUID workspaceId, UUID projectId) {
        try {
            Object result = entityManager.createNativeQuery(
                            "UPDATE projects SET event_sequence = event_sequence + 1 "
                                    + "WHERE id = :projectId AND workspace_id = :workspaceId "
                                    + "RETURNING event_sequence")
                    .setParameter("projectId", projectId)
                    .setParameter("workspaceId", workspaceId)
                    .getSingleResult();
            return Optional.ofNullable(result).map(value -> ((Number) value).longValue());
        } catch (NoResultException e) {
            return Optional.empty();
        }
    }
}
