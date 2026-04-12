import { useCallback, useEffect, useState } from 'react';
import { ApiError } from '../api/client';
import { listProjectMembers, putProjectMember, removeProjectMember } from '../api/tasks';
import { listMembers } from '../api/workspaces';
import Modal from './Modal';
import { useToast } from '../state/Toast';
import type { ProjectMember, ProjectRole, WorkspaceMember } from '../api/types';

const ROLE_OPTIONS: ProjectRole[] = ['PROJECT_CONTRIBUTOR', 'PROJECT_VIEWER', 'PROJECT_OWNER'];

interface ProjectMembersModalProps {
  workspaceId: string;
  projectId: string;
  currentUserId: string | null;
  onClose: () => void;
  onChanged: () => void;
}

export default function ProjectMembersModal({
  workspaceId,
  projectId,
  currentUserId,
  onClose,
  onChanged,
}: ProjectMembersModalProps) {
  const toast = useToast();
  const [members, setMembers] = useState<ProjectMember[]>([]);
  const [candidates, setCandidates] = useState<WorkspaceMember[]>([]);
  const [selectedUserId, setSelectedUserId] = useState('');
  const [manualUserId, setManualUserId] = useState('');
  const [role, setRole] = useState<ProjectRole>('PROJECT_CONTRIBUTOR');
  const [busy, setBusy] = useState(false);

  const load = useCallback(async () => {
    const [memberResult, candidateResult] = await Promise.allSettled([
      listProjectMembers(workspaceId, projectId),
      listMembers(workspaceId),
    ]);
    if (memberResult.status === 'fulfilled') setMembers(memberResult.value);
    if (candidateResult.status === 'fulfilled') setCandidates(candidateResult.value);
  }, [workspaceId, projectId]);

  useEffect(() => {
    void load();
  }, [load]);

  const labelFor = (userId: string): string =>
    candidates.find((c) => c.userId === userId)?.email ?? `${userId.slice(0, 8)}…`;

  // You can't add yourself (you're already a member/owner here), filtering
  // yourself out also stops an accidental self-demotion via the role select.
  const selectable = candidates.filter((c) => c.userId !== currentUserId);
  const ownerCount = members.filter((m) => m.role === 'PROJECT_OWNER').length;

  const handleSelect = (userId: string) => {
    setSelectedUserId(userId);
    const existing = members.find((m) => m.userId === userId);
    if (existing) setRole(existing.role);
  };

  const add = async () => {
    const targetId = (selectable.length > 0 ? selectedUserId : manualUserId).trim();
    if (!targetId) {
      toast('Choose a workspace member to add.', 'error');
      return;
    }
    setBusy(true);
    try {
      await putProjectMember(workspaceId, projectId, targetId, role);
      toast('Project member saved.', 'success');
      setSelectedUserId('');
      setManualUserId('');
      await load();
      onChanged();
    } catch (e) {
      toast(e instanceof ApiError ? e.message : 'Could not add the member.', 'error');
    } finally {
      setBusy(false);
    }
  };

  const remove = async (userId: string) => {
    setBusy(true);
    try {
      await removeProjectMember(workspaceId, projectId, userId);
      await load();
      onChanged();
    } catch (e) {
      toast(e instanceof ApiError ? e.message : 'Could not remove the member.', 'error');
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal title="Project members" onClose={onClose}>
      <div className="space-y-4">
        <div className="overflow-hidden rounded border border-slate-200">
          {members.map((member) => (
            <div
              key={member.userId}
              className="flex items-center justify-between border-b border-slate-100 px-3 py-2 text-sm last:border-0"
            >
              <span>
                {labelFor(member.userId)}{' '}
                <span className="text-slate-400">· {member.role.replace('PROJECT_', '')}</span>
              </span>
              {member.role === 'PROJECT_OWNER' && ownerCount === 1 ? (
                <span className="text-xs text-slate-400">Owner</span>
              ) : (
                <button
                  type="button"
                  disabled={busy}
                  onClick={() => void remove(member.userId)}
                  className="rounded border border-slate-300 px-2 py-0.5 text-xs hover:bg-slate-50 disabled:opacity-50"
                >
                  Remove
                </button>
              )}
            </div>
          ))}
          {members.length === 0 && <p className="px-3 py-2 text-sm text-slate-500">No explicit members yet.</p>}
        </div>

        <div>
          <h3 className="mb-2 text-sm font-medium">Add or update a member</h3>
          {selectable.length > 0 ? (
            <select
              value={selectedUserId}
              onChange={(e) => handleSelect(e.target.value)}
              className="mb-2 w-full rounded border border-slate-300 px-2 py-2 text-sm"
            >
              <option value="">Select a workspace member…</option>
              {selectable.map((c) => (
                <option key={c.userId} value={c.userId}>
                  {c.name} ({c.email})
                </option>
              ))}
            </select>
          ) : (
            <input
              value={manualUserId}
              onChange={(e) => setManualUserId(e.target.value)}
              placeholder="User ID (UUID) — you can't list workspace members"
              className="mb-2 w-full rounded border border-slate-300 px-3 py-2 text-sm"
            />
          )}
          <div className="flex gap-2">
            <select
              value={role}
              onChange={(e) => setRole(e.target.value as ProjectRole)}
              className="flex-1 rounded border border-slate-300 px-2 py-2 text-sm"
            >
              {ROLE_OPTIONS.map((r) => (
                <option key={r} value={r}>
                  {r.replace('PROJECT_', '')}
                </option>
              ))}
            </select>
            <button
              type="button"
              disabled={busy}
              onClick={() => void add()}
              className="rounded bg-slate-900 px-3 py-2 text-sm font-medium text-white disabled:opacity-50"
            >
              Add member
            </button>
          </div>
          <p className="mt-2 text-xs text-slate-400">
            Required to give a workspace GUEST access to this (especially private) project. Backend rejects the last
            owner's removal.
          </p>
        </div>
      </div>
    </Modal>
  );
}
