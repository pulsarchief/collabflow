import { useCallback, useEffect, useState } from 'react';
import { Navigate } from 'react-router-dom';
import { ApiError } from '../api/client';
import { getAdminStatus, listAdminWorkspaces, listAuditLogs, patchWorkspaceStatus } from '../api/admin';
import Modal from '../components/Modal';
import { useAuth } from '../state/AuthContext';
import { useToast } from '../state/Toast';
import type { AdminStatus, AdminWorkspace, AuditLog, PageResponse } from '../api/types';

const PAGE_SIZE = 20;

export default function AdminPage() {
  const { user, loading } = useAuth();
  const toast = useToast();
  const [status, setStatus] = useState<AdminStatus | null>(null);
  const [workspaces, setWorkspaces] = useState<PageResponse<AdminWorkspace> | null>(null);
  const [auditLogs, setAuditLogs] = useState<PageResponse<AuditLog> | null>(null);
  const [workspacePage, setWorkspacePage] = useState(0);
  const [auditPage, setAuditPage] = useState(0);
  const [suspendTarget, setSuspendTarget] = useState<AdminWorkspace | null>(null);
  const [reason, setReason] = useState('');

  const loadAll = useCallback(async () => {
    const [statusResult, workspaceResult, auditResult] = await Promise.allSettled([
      getAdminStatus(),
      listAdminWorkspaces(workspacePage, PAGE_SIZE),
      listAuditLogs(auditPage, PAGE_SIZE),
    ]);
    if (statusResult.status === 'fulfilled') setStatus(statusResult.value);
    if (workspaceResult.status === 'fulfilled') setWorkspaces(workspaceResult.value);
    if (auditResult.status === 'fulfilled') setAuditLogs(auditResult.value);
  }, [workspacePage, auditPage]);

  useEffect(() => {
    void loadAll();
  }, [loadAll]);

  if (loading) return <p className="p-8 text-center text-sm text-slate-500">Loading…</p>;
  if (user && user.platformRole === 'USER') return <Navigate to="/" replace />;

  const isAdmin = user?.platformRole === 'PLATFORM_ADMIN';

  const submitStatusChange = async () => {
    if (!suspendTarget || !reason.trim()) return;
    const nextStatus = suspendTarget.status === 'ACTIVE' ? 'SUSPENDED' : 'ACTIVE';
    try {
      await patchWorkspaceStatus(suspendTarget.id, nextStatus, reason.trim());
      toast(`Workspace ${nextStatus === 'SUSPENDED' ? 'suspended' : 'restored'}.`, 'success');
      setSuspendTarget(null);
      setReason('');
      await loadAll();
    } catch (e) {
      toast(e instanceof ApiError ? e.message : 'Could not update workspace status.', 'error');
    }
  };

  return (
    <main className="mx-auto max-w-4xl p-4">
      <h1 className="mb-3 text-xl font-semibold">Platform admin</h1>

      {status && (
        <div className="mb-6 grid grid-cols-2 gap-2 text-center sm:grid-cols-5">
          {[
            ['Users', status.userCount],
            ['Locked users', status.lockedUserCount],
            ['Workspaces', status.workspaceCount],
            ['Active', status.activeWorkspaceCount],
            ['Suspended', status.suspendedWorkspaceCount],
          ].map(([label, value]) => (
            <div key={label} className="rounded-lg bg-white p-3 shadow-sm ring-1 ring-slate-200">
              <p className="text-lg font-semibold">{value}</p>
              <p className="text-xs text-slate-500">{label}</p>
            </div>
          ))}
        </div>
      )}

      <h2 className="mb-2 text-base font-medium">Workspaces</h2>
      <div className="overflow-x-auto rounded-lg bg-white shadow-sm ring-1 ring-slate-200">
        <table className="w-full text-left text-sm">
          <thead className="border-b border-slate-200 text-xs text-slate-500">
            <tr>
              <th className="px-3 py-2">Name</th>
              <th className="px-3 py-2">Status</th>
              <th className="px-3 py-2">Members</th>
              <th className="px-3 py-2">Created</th>
              {isAdmin && <th className="px-3 py-2">Action</th>}
            </tr>
          </thead>
          <tbody>
            {workspaces?.content.map((ws) => (
              <tr key={ws.id} className="border-b border-slate-100 last:border-0">
                <td className="px-3 py-2">{ws.name}</td>
                <td className="px-3 py-2">
                  <span
                    className={`rounded px-2 py-0.5 text-xs font-medium ${
                      ws.status === 'ACTIVE' ? 'bg-green-100 text-green-800' : 'bg-red-100 text-red-800'
                    }`}
                  >
                    {ws.status}
                  </span>
                </td>
                <td className="px-3 py-2">{ws.memberCount}</td>
                <td className="px-3 py-2">{new Date(ws.createdAt).toLocaleDateString()}</td>
                {isAdmin && (
                  <td className="px-3 py-2">
                    <button
                      type="button"
                      onClick={() => {
                        setReason('');
                        setSuspendTarget(ws);
                      }}
                      className={`rounded border px-2 py-1 text-xs ${
                        ws.status === 'ACTIVE'
                          ? 'border-red-300 text-red-700 hover:bg-red-50'
                          : 'border-green-300 text-green-700 hover:bg-green-50'
                      }`}
                    >
                      {ws.status === 'ACTIVE' ? 'Suspend' : 'Unsuspend'}
                    </button>
                  </td>
                )}
              </tr>
            ))}
          </tbody>
        </table>
        {workspaces && workspaces.content.length === 0 && (
          <p className="px-3 py-2 text-sm text-slate-500">No workspaces.</p>
        )}
      </div>
      <div className="mt-2 flex items-center gap-2 text-sm">
        <button
          type="button"
          disabled={workspacePage <= 0}
          onClick={() => setWorkspacePage((p) => Math.max(0, p - 1))}
          className="rounded border border-slate-300 px-2 py-1 disabled:opacity-40"
        >
          Prev
        </button>
        <span className="text-slate-500">
          Page {workspacePage + 1} of {Math.max(1, workspaces?.totalPages ?? 1)}
        </span>
        <button
          type="button"
          disabled={!workspaces || workspacePage >= workspaces.totalPages - 1}
          onClick={() => setWorkspacePage((p) => p + 1)}
          className="rounded border border-slate-300 px-2 py-1 disabled:opacity-40"
        >
          Next
        </button>
      </div>

      <h2 className="mt-8 mb-2 text-base font-medium">Audit logs</h2>
      <div className="overflow-x-auto rounded-lg bg-white shadow-sm ring-1 ring-slate-200">
        <table className="w-full text-left text-sm">
          <thead className="border-b border-slate-200 text-xs text-slate-500">
            <tr>
              <th className="px-3 py-2">Time</th>
              <th className="px-3 py-2">Action</th>
              <th className="px-3 py-2">Target</th>
              <th className="px-3 py-2">Actor</th>
              <th className="px-3 py-2">Reason</th>
            </tr>
          </thead>
          <tbody>
            {auditLogs?.content.map((log) => (
              <tr key={log.id} className="border-b border-slate-100 align-top last:border-0">
                <td className="px-3 py-2 whitespace-nowrap">{new Date(log.createdAt).toLocaleString()}</td>
                <td className="px-3 py-2">{log.action}</td>
                <td className="px-3 py-2">
                  {log.targetType} <span className="text-slate-400">{log.targetId.slice(0, 8)}</span>
                </td>
                <td className="px-3 py-2 text-slate-400">{log.actorId.slice(0, 8)}</td>
                <td className="px-3 py-2">{log.reason}</td>
              </tr>
            ))}
          </tbody>
        </table>
        {auditLogs && auditLogs.content.length === 0 && (
          <p className="px-3 py-2 text-sm text-slate-500">No audit entries yet.</p>
        )}
      </div>
      <div className="mt-2 flex items-center gap-2 text-sm">
        <button
          type="button"
          disabled={auditPage <= 0}
          onClick={() => setAuditPage((p) => Math.max(0, p - 1))}
          className="rounded border border-slate-300 px-2 py-1 disabled:opacity-40"
        >
          Prev
        </button>
        <span className="text-slate-500">
          Page {auditPage + 1} of {Math.max(1, auditLogs?.totalPages ?? 1)}
        </span>
        <button
          type="button"
          disabled={!auditLogs || auditPage >= auditLogs.totalPages - 1}
          onClick={() => setAuditPage((p) => p + 1)}
          className="rounded border border-slate-300 px-2 py-1 disabled:opacity-40"
        >
          Next
        </button>
      </div>

      {suspendTarget && (
        <Modal
          title={`${suspendTarget.status === 'ACTIVE' ? 'Suspend' : 'Unsuspend'} workspace?`}
          onClose={() => setSuspendTarget(null)}
        >
          <p className="mb-3 text-sm text-slate-600">
            {suspendTarget.name} — a reason is required and will be written to the audit log.
          </p>
          <textarea
            value={reason}
            onChange={(e) => setReason(e.target.value)}
            rows={3}
            placeholder="Reason (required)"
            className="w-full rounded border border-slate-300 px-3 py-2 text-sm"
          />
          <div className="mt-3 flex justify-end gap-2">
            <button
              type="button"
              onClick={() => setSuspendTarget(null)}
              className="rounded border border-slate-300 px-3 py-2 text-sm"
            >
              Cancel
            </button>
            <button
              type="button"
              disabled={!reason.trim()}
              onClick={() => void submitStatusChange()}
              className="rounded bg-slate-900 px-3 py-2 text-sm font-medium text-white disabled:opacity-50"
            >
              Confirm
            </button>
          </div>
        </Modal>
      )}
    </main>
  );
}
