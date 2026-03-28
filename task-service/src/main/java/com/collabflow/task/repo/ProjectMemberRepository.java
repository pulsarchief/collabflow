package com.collabflow.task.repo;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import com.collabflow.task.model.ProjectMember;

public interface ProjectMemberRepository extends JpaRepository<ProjectMember, UUID> {

    List<ProjectMember> findByProjectIdOrderByUserIdAsc(UUID projectId);

    Optional<ProjectMember> findByProjectIdAndUserId(UUID projectId, UUID userId);

    boolean existsByProjectIdAndUserId(UUID projectId, UUID userId);

    void deleteByProjectId(UUID projectId);

    List<ProjectMember> findByUserIdAndProjectIdIn(UUID userId, List<UUID> projectIds);

    @Modifying
    @Query("delete from ProjectMember pm where pm.userId = :userId and pm.projectId in "
            + "(select p.id from Project p where p.workspaceId = :workspaceId)")
    void deleteByUserIdAndWorkspaceId(UUID userId, UUID workspaceId);

    @Modifying
    @Query("delete from ProjectMember pm where pm.projectId in "
            + "(select p.id from Project p where p.workspaceId = :workspaceId)")
    void deleteByWorkspaceId(UUID workspaceId);
}
