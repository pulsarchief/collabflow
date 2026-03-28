package com.collabflow.user.repo;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

import com.collabflow.common.enums.WorkspaceRole;
import com.collabflow.user.model.WorkspaceMember;
import com.collabflow.user.model.WorkspaceMemberId;

public interface WorkspaceMemberRepository extends JpaRepository<WorkspaceMember, WorkspaceMemberId> {

    List<WorkspaceMember> findByIdWorkspaceIdOrderByCreatedAtAsc(UUID workspaceId);

    List<WorkspaceMember> findByIdUserIdOrderByCreatedAtAsc(UUID userId);

    long countByIdWorkspaceId(UUID workspaceId);

    Optional<WorkspaceMember> findByIdWorkspaceIdAndRole(UUID workspaceId, WorkspaceRole role);

    interface WorkspaceCount {
        UUID getWorkspaceId();

        long getCount();
    }

    @Query("select m.id.workspaceId as workspaceId, count(m) as count from WorkspaceMember m "
            + "where m.id.workspaceId in :workspaceIds group by m.id.workspaceId")
    List<WorkspaceCount> countByWorkspaceIds(List<UUID> workspaceIds);
}
