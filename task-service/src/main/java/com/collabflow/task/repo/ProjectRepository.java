package com.collabflow.task.repo;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import com.collabflow.task.model.Project;

public interface ProjectRepository extends JpaRepository<Project, UUID> {

    Optional<Project> findByIdAndWorkspaceId(UUID id, UUID workspaceId);

    List<Project> findByWorkspaceIdOrderByCreatedAtAsc(UUID workspaceId);

    @Modifying
    @Query("delete from Project p where p.workspaceId = :workspaceId")
    void deleteByWorkspaceId(UUID workspaceId);
}
