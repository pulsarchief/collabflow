package com.collabflow.task.service;

import java.time.Instant;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.collabflow.common.dto.InternalMembershipResponse;
import com.collabflow.common.enums.WorkspaceRole;
import com.collabflow.common.enums.WorkspaceStatus;
import com.collabflow.common.exception.ResourceNotFoundException;
import com.collabflow.task.model.WorkspaceMemberProjection;
import com.collabflow.task.model.WorkspaceMemberProjectionId;
import com.collabflow.task.repo.WorkspaceMemberProjectionRepository;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class WorkspaceProjectionService {

    private final WorkspaceMemberProjectionRepository projectionRepository;
    private final WorkspaceProjectionClient projectionClient;
    private final PlatformTransactionManager transactionManager;

    public WorkspaceMemberProjection resolve(UUID workspaceId, UUID userId, String token) {
        var existing = projectionRepository.findById(new WorkspaceMemberProjectionId(workspaceId, userId));
        if (existing.isPresent()) {
            return existing.get();
        }
        return projectionClient.fetch(workspaceId, userId, token)
                .map(this::backfill)
                .orElseThrow(() -> new ResourceNotFoundException("Workspace not found"));
    }

    private WorkspaceMemberProjection backfill(InternalMembershipResponse response) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(
                org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        try {
            WorkspaceMemberProjection result = template.execute(status -> {
                WorkspaceMemberProjectionId id = new WorkspaceMemberProjectionId(
                        response.getWorkspaceId(), response.getUserId());
                var present = projectionRepository.findById(id);
                if (present.isPresent()) {
                    return present.get();
                }
                WorkspaceMemberProjection projection = new WorkspaceMemberProjection(
                        id, response.getWorkspaceRole(), response.getWorkspaceStatus(), Instant.now());
                return projectionRepository.saveAndFlush(projection);
            });
            if (result != null) {
                return result;
            }
        } catch (DataIntegrityViolationException e) {
            return projectionRepository
                    .findById(new WorkspaceMemberProjectionId(response.getWorkspaceId(), response.getUserId()))
                    .orElseThrow(() -> new ResourceNotFoundException("Workspace not found"));
        }
        throw new ResourceNotFoundException("Workspace not found");
    }

    @Transactional
    public void upsertFromEvent(UUID workspaceId, UUID userId, WorkspaceRole role, WorkspaceStatus status) {
        WorkspaceMemberProjectionId id = new WorkspaceMemberProjectionId(workspaceId, userId);
        WorkspaceMemberProjection projection = projectionRepository.findById(id)
                .orElseGet(() -> new WorkspaceMemberProjection(id, role, status, Instant.now()));
        projection.setWorkspaceRole(role);
        projection.setWorkspaceStatus(status);
        projection.setUpdatedAt(Instant.now());
        projectionRepository.save(projection);
    }

    @Transactional
    public void deleteMembership(UUID workspaceId, UUID userId) {
        projectionRepository.deleteById(new WorkspaceMemberProjectionId(workspaceId, userId));
    }

    @Transactional
    public void updateStatusForWorkspace(UUID workspaceId, WorkspaceStatus status) {
        projectionRepository.updateStatusByWorkspaceId(workspaceId, status, Instant.now());
    }

    @Transactional
    public void deleteWorkspace(UUID workspaceId) {
        projectionRepository.deleteByWorkspaceId(workspaceId);
    }
}
