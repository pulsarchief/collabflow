package com.collabflow.user.repo;

import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import com.collabflow.common.enums.WorkspaceStatus;
import com.collabflow.user.model.Workspace;

public interface WorkspaceRepository extends JpaRepository<Workspace, UUID> {

    Page<Workspace> findAllByStatus(WorkspaceStatus status, Pageable pageable);

    Page<Workspace> findAllByOrderByCreatedAtDesc(Pageable pageable);

    long countByStatus(WorkspaceStatus status);
}
