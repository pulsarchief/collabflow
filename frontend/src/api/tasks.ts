import { request } from './client';
import type {
  EventsResponse,
  Project,
  ProjectCreateRequest,
  ProjectMember,
  ProjectRole,
  ProjectSummary,
  TaskCreateRequest,
  TaskResponse,
  TaskUpdateRequest,
} from './types';

function projectBase(workspaceId: string, projectId: string): string {
  return `/workspaces/${workspaceId}/projects/${projectId}`;
}

export function getProject(workspaceId: string, projectId: string): Promise<Project> {
  return request(projectBase(workspaceId, projectId));
}

export function listProjects(workspaceId: string): Promise<Project[]> {
  return request(`/workspaces/${workspaceId}/projects`);
}

export function createProject(workspaceId: string, req: ProjectCreateRequest): Promise<Project> {
  return request(`/workspaces/${workspaceId}/projects`, { method: 'POST', body: req });
}

export function listProjectMembers(workspaceId: string, projectId: string): Promise<ProjectMember[]> {
  return request(`${projectBase(workspaceId, projectId)}/members`);
}

export function putProjectMember(
  workspaceId: string,
  projectId: string,
  userId: string,
  role: ProjectRole,
): Promise<ProjectMember> {
  return request(`${projectBase(workspaceId, projectId)}/members/${userId}`, {
    method: 'PUT',
    body: { role },
  });
}

export function removeProjectMember(workspaceId: string, projectId: string, userId: string): Promise<void> {
  return request(`${projectBase(workspaceId, projectId)}/members/${userId}`, { method: 'DELETE' });
}

export function listTasks(workspaceId: string, projectId: string): Promise<TaskResponse[]> {
  return request(`${projectBase(workspaceId, projectId)}/tasks`);
}

export function createTask(
  workspaceId: string,
  projectId: string,
  req: TaskCreateRequest,
): Promise<TaskResponse> {
  return request(`${projectBase(workspaceId, projectId)}/tasks`, { method: 'POST', body: req });
}

export function updateTask(
  workspaceId: string,
  projectId: string,
  taskId: string,
  req: TaskUpdateRequest,
): Promise<TaskResponse> {
  return request(`${projectBase(workspaceId, projectId)}/tasks/${taskId}`, {
    method: 'PATCH',
    body: req,
  });
}

export function deleteTask(workspaceId: string, projectId: string, taskId: string): Promise<void> {
  return request(`${projectBase(workspaceId, projectId)}/tasks/${taskId}`, { method: 'DELETE' });
}

export function getEvents(
  workspaceId: string,
  projectId: string,
  afterSeq: number,
): Promise<EventsResponse> {
  return request(`${projectBase(workspaceId, projectId)}/events?afterSeq=${afterSeq}`);
}

export function getSummary(workspaceId: string, projectId: string): Promise<ProjectSummary> {
  return request(`${projectBase(workspaceId, projectId)}/summary`);
}
