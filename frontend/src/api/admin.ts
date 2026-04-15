import { request } from './client';
import type { AdminStatus, AdminWorkspace, AuditLog, PageResponse, WorkspaceStatus } from './types';

export function getAdminStatus(): Promise<AdminStatus> {
  return request('/admin/status');
}

export function listAdminWorkspaces(page: number, size = 20): Promise<PageResponse<AdminWorkspace>> {
  return request(`/admin/workspaces?page=${page}&size=${size}`);
}

export function patchWorkspaceStatus(
  workspaceId: string,
  status: WorkspaceStatus,
  reason: string,
): Promise<AdminWorkspace> {
  return request(`/admin/workspaces/${workspaceId}/status`, {
    method: 'PATCH',
    body: { status, reason },
  });
}

export function listAuditLogs(page: number, size = 20): Promise<PageResponse<AuditLog>> {
  return request(`/admin/audit-logs?page=${page}&size=${size}`);
}
