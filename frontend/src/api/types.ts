export type PlatformRole = 'USER' | 'PLATFORM_SUPPORT' | 'PLATFORM_ADMIN';

export type WorkspaceRole =
  | 'WORKSPACE_OWNER'
  | 'WORKSPACE_ADMIN'
  | 'WORKSPACE_MEMBER'
  | 'WORKSPACE_GUEST';

export type WorkspaceStatus = 'ACTIVE' | 'SUSPENDED';
export type ProjectVisibility = 'WORKSPACE' | 'PRIVATE';
export type ProjectRole = 'PROJECT_OWNER' | 'PROJECT_CONTRIBUTOR' | 'PROJECT_VIEWER';
export type TaskStatus = 'BACKLOG' | 'IN_PROGRESS' | 'DONE';
export type TaskPriority = 'LOW' | 'MEDIUM' | 'HIGH' | 'URGENT';

export const TASK_STATUSES: TaskStatus[] = ['BACKLOG', 'IN_PROGRESS', 'DONE'];
export const TASK_PRIORITIES: TaskPriority[] = ['LOW', 'MEDIUM', 'HIGH', 'URGENT'];

const workspaceRank: Record<WorkspaceRole, number> = {
  WORKSPACE_GUEST: 1,
  WORKSPACE_MEMBER: 2,
  WORKSPACE_ADMIN: 3,
  WORKSPACE_OWNER: 4,
};

const projectRank: Record<ProjectRole, number> = {
  PROJECT_VIEWER: 1,
  PROJECT_CONTRIBUTOR: 2,
  PROJECT_OWNER: 3,
};

export function workspaceAtLeast(role: WorkspaceRole, minimum: WorkspaceRole): boolean {
  return workspaceRank[role] >= workspaceRank[minimum];
}

export function projectAtLeast(role: ProjectRole | null | undefined, minimum: ProjectRole): boolean {
  return role != null && projectRank[role] >= projectRank[minimum];
}

export interface ErrorResponse {
  timestamp: string;
  status: number;
  error: string;
  message: string;
  path: string;
  fieldErrors?: Record<string, string> | null;
}

export interface AuthResponse {
  token: string;
  userId: string;
  email: string;
  name: string;
  platformRole: PlatformRole;
}

export interface WorkspaceSummary {
  id: string;
  name: string;
  status: WorkspaceStatus;
  role: WorkspaceRole;
}

export interface UserMe {
  userId: string;
  email: string;
  name: string;
  platformRole: PlatformRole;
  workspaces: WorkspaceSummary[];
}

export interface Workspace {
  id: string;
  name: string;
  status: WorkspaceStatus;
  createdBy: string | null;
  createdAt: string | null;
  role: WorkspaceRole;
  memberCount: number | null;
}

export interface WorkspaceMember {
  userId: string;
  email: string;
  name: string;
  role: WorkspaceRole;
  createdAt: string;
}

export interface InviteCreateRequest {
  role?: WorkspaceRole;
  maxUses?: number;
  expiresInDays?: number;
}

export interface InviteCreateResponse {
  id: string;
  token: string;
  role: WorkspaceRole;
  expiresAt: string;
  maxUses: number;
  createdAt: string;
}

export interface Invite {
  id: string;
  role: WorkspaceRole;
  invitedBy: string;
  expiresAt: string;
  maxUses: number;
  usedCount: number;
  revokedAt: string | null;
  createdAt: string;
}

export interface InviteAcceptResponse {
  workspaceId: string;
  userId: string;
  role: WorkspaceRole;
  status: WorkspaceStatus;
}

export interface Project {
  id: string;
  name: string;
  description: string | null;
  workspaceId: string;
  visibility: ProjectVisibility;
  ownerId: string;
  createdAt: string;
  effectiveRole: ProjectRole | null;
  eventSequence: number;
}

export interface ProjectCreateRequest {
  name: string;
  description?: string;
  visibility?: ProjectVisibility;
}

export interface ProjectMember {
  userId: string;
  role: ProjectRole;
}

export interface TaskResponse {
  id: string;
  projectId: string;
  workspaceId: string;
  assignedTo: string | null;
  title: string;
  description: string | null;
  status: TaskStatus;
  priority: TaskPriority;
  position: number;
  createdBy: string;
  createdAt: string;
  updatedAt: string;
  version: number;
}

export interface TaskCreateRequest {
  title: string;
  description?: string;
  assignedTo?: string;
  priority?: TaskPriority;
  position?: number;
}

export interface TaskUpdateRequest {
  status?: TaskStatus;
  title?: string;
  description?: string;
  priority?: TaskPriority;
  position?: number;
  assignedTo?: string;
  version?: number;
}

export interface TaskEvent {
  eventId: string;
  type: string;
  taskId: string;
  projectId: string;
  workspaceId: string | null;
  sequenceNumber: number | null;
  occurredAt: string;
  title: string | null;
  description: string | null;
  assignedTo: string | null;
  status: string | null;
  priority: string | null;
  position: number | null;
  version: number | null;
  updatedBy: string | null;
}

export interface EventsResponse {
  events: TaskEvent[];
  latestSeq: number;
  hasMore: boolean;
}

export interface ProjectSummary {
  statusCounts: Partial<Record<TaskStatus, number>>;
  priorityCounts: Partial<Record<TaskPriority, number>>;
  assigneeOpenCounts: Record<string, number>;
}

export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface AdminStatus {
  userCount: number;
  lockedUserCount: number;
  workspaceCount: number;
  activeWorkspaceCount: number;
  suspendedWorkspaceCount: number;
}

export interface AdminWorkspace {
  id: string;
  name: string;
  status: WorkspaceStatus;
  createdBy: string;
  createdAt: string;
  memberCount: number;
}

export interface AuditLog {
  id: string;
  actorId: string;
  action: string;
  targetType: string;
  targetId: string;
  reason: string;
  createdAt: string;
}
