package com.collabflow.task.repo;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.collabflow.task.model.Project;

public interface ProjectRepository extends JpaRepository<Project, UUID> {
}
