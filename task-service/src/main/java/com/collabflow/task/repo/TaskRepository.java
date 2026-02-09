package com.collabflow.task.repo;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.collabflow.task.model.Project;
import com.collabflow.task.model.Task;

public interface TaskRepository extends JpaRepository<Task, UUID> {

    List<Task> findByProject(Project project);
}
