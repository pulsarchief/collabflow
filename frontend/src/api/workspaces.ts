import { request } from './client';
import type {
  Invite,
  InviteAcceptResponse,
  InviteCreateRequest,
  InviteCreateResponse,
  Workspace,
  WorkspaceMember,
} from './types';

export function listWorkspaces(): Promise<Workspace[]> {
  return request('/workspaces');
}

export function getWorkspace(workspaceId: string): Promise<Workspace> {
  return request(`/workspaces/${workspaceId}`);
}

export function createWorkspace(name: string): Promise<Workspace> {
  return request('/workspaces', { method: 'POST', body: { name } });
}

export function listMembers(workspaceId: string): Promise<WorkspaceMember[]> {
  return request(`/workspaces/${workspaceId}/members`);
}

export function createInvite(workspaceId: string, req: InviteCreateRequest): Promise<InviteCreateResponse> {
  return request(`/workspaces/${workspaceId}/invites`, { method: 'POST', body: req });
}

export function listInvites(workspaceId: string): Promise<Invite[]> {
  return request(`/workspaces/${workspaceId}/invites`);
}

export function revokeInvite(workspaceId: string, inviteId: string): Promise<void> {
  return request(`/workspaces/${workspaceId}/invites/${inviteId}`, { method: 'DELETE' });
}

export function acceptInvite(token: string): Promise<InviteAcceptResponse> {
  return request(`/invites/${token}/accept`, { method: 'POST' });
}
