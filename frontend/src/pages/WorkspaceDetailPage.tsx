import { useCallback, useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { Link, useParams } from 'react-router-dom';
import { ApiError } from '../api/client';
import { createProject, listProjects } from '../api/tasks';
import {
  createInvite,
  getWorkspace,
  listInvites,
  listMembers,
  revokeInvite,
} from '../api/workspaces';
import Modal from '../components/Modal';
import type { Invite, Project, ProjectVisibility, Workspace, WorkspaceMember, WorkspaceRole } from '../api/types';
import { useToast } from '../state/Toast';

const INVITE_ROLES: { value: WorkspaceRole; label: string }[] = [
  { value: 'WORKSPACE_MEMBER', label: 'Member' },
  { value: 'WORKSPACE_ADMIN', label: 'Admin' },
  { value: 'WORKSPACE_GUEST', label: 'Guest' },
];

export default function WorkspaceDetailPage() {
  const { wsId = '' } = useParams();
  const toast = useToast();
  const [workspace, setWorkspace] = useState<Workspace | null>(null);
  const [projects, setProjects] = useState<Project[]>([]);
  const [members, setMembers] = useState<WorkspaceMember[]>([]);
  const [invites, setInvites] = useState<Invite[]>([]);
  const [loading, setLoading] = useState(true);
  const [projectsError, setProjectsError] = useState<string | null>(null);

  const [projectName, setProjectName] = useState('');
  const [projectDescription, setProjectDescription] = useState('');
  const [visibility, setVisibility] = useState<ProjectVisibility>('PRIVATE');
  const [creating, setCreating] = useState(false);

  const [inviteOpen, setInviteOpen] = useState(false);
  const [inviteRole, setInviteRole] = useState<WorkspaceRole>('WORKSPACE_MEMBER');
  const [createdLink, setCreatedLink] = useState<string | null>(null);

  const loadProjects = useCallback(async () => {
    try {
      setProjects(await listProjects(wsId));
      setProjectsError(null);
    } catch (e) {
      setProjects([]);
      setProjectsError(
        e instanceof ApiError && e.status === 403
          ? 'Projects are unavailable while this workspace is suspended.'
          : e instanceof ApiError
            ? e.message
            : 'Could not load projects.',
      );
    }
  }, [wsId]);

  const loadInvites = useCallback(async () => {
    try {
      setInvites(await listInvites(wsId));
    } catch {
      setInvites([]);
    }
  }, [wsId]);

  useEffect(() => {
    let cancelled = false;
    (async () => {
      try {
        const ws = await getWorkspace(wsId);
        if (cancelled) return;
        setWorkspace(ws);
        await loadProjects();
        if (ws.role === 'WORKSPACE_ADMIN' || ws.role === 'WORKSPACE_OWNER') {
          const [memberList] = await Promise.all([
            listMembers(wsId).catch(() => [] as WorkspaceMember[]),
          ]);
          if (!cancelled) setMembers(memberList);
          void loadInvites();
        }
      } catch (e) {
        if (!cancelled) {
          toast(e instanceof ApiError ? e.message : 'Could not load workspace.', 'error');
        }
      } finally {
        if (!cancelled) setLoading(false);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [wsId, loadProjects, loadInvites, toast]);

  const submitProject = async (event: FormEvent) => {
    event.preventDefault();
    setCreating(true);
    try {
      await createProject(wsId, {
        name: projectName.trim(),
        description: projectDescription.trim() || undefined,
        visibility,
      });
      setProjectName('');
      setProjectDescription('');
      toast('Project created.', 'success');
      await loadProjects();
    } catch (e) {
      toast(e instanceof ApiError ? e.message : 'Could not create project.', 'error');
    } finally {
      setCreating(false);
    }
  };

  const closeInviteModal = () => {
    setInviteOpen(false);
    setCreatedLink(null);
    void loadInvites();
  };

  const generateInvite = async () => {
    try {
      const created = await createInvite(wsId, { role: inviteRole });
      setCreatedLink(`${window.location.origin}/invite/${created.token}`);
    } catch (e) {
      toast(e instanceof ApiError ? e.message : 'Could not create invite.', 'error');
    }
  };

  const copyLink = async () => {
    if (!createdLink) return;
    try {
      await navigator.clipboard.writeText(createdLink);
      toast('Invite link copied.', 'success');
    } catch {
      toast('Copy failed — select the link and copy manually.', 'error');
    }
  };

  const revoke = async (inviteId: string) => {
    try {
      await revokeInvite(wsId, inviteId);
      await loadInvites();
    } catch (e) {
      toast(e instanceof ApiError ? e.message : 'Could not revoke invite.', 'error');
    }
  };

  if (loading) return <p className="p-8 text-center text-sm text-slate-500">Loading…</p>;
  if (!workspace) {
    return (
      <main className="mx-auto max-w-3xl p-4">
        <p className="text-sm text-red-700">Workspace not found.</p>
        <Link to="/" className="text-sm text-sky-700 hover:underline">
          ← Back to workspaces
        </Link>
      </main>
    );
  }

  const role = workspace.role;
  const isGuest = role === 'WORKSPACE_GUEST';
  const canManage = role === 'WORKSPACE_ADMIN' || role === 'WORKSPACE_OWNER';

  return (
    <main className="mx-auto max-w-3xl p-4">
      <Link to="/" className="text-sm text-sky-700 hover:underline">
        ← Workspaces
      </Link>
      <div className="mt-2 flex items-center gap-2">
        <h1 className="text-xl font-semibold">{workspace.name}</h1>
        <span
          className={`rounded px-2 py-0.5 text-xs font-medium ${
            workspace.status === 'ACTIVE' ? 'bg-green-100 text-green-800' : 'bg-red-100 text-red-800'
          }`}
        >
          {workspace.status}
        </span>
        <span className="rounded bg-slate-100 px-2 py-0.5 text-xs text-slate-700">
          {role.replace('WORKSPACE_', '')}
        </span>
      </div>

      {workspace.status === 'SUSPENDED' && (
        <p className="mt-3 rounded bg-red-50 px-3 py-2 text-sm text-red-700">
          This workspace is suspended by a platform administrator. Projects and tasks are read-blocked until it is
          restored.
        </p>
      )}

      {!isGuest && (
        <form onSubmit={submitProject} className="mt-4 space-y-2 rounded-lg bg-white p-3 shadow-sm ring-1 ring-slate-200">
          <h2 className="text-sm font-medium">Create project</h2>
          <div className="flex flex-wrap gap-2">
            <input
              required
              value={projectName}
              onChange={(e) => setProjectName(e.target.value)}
              placeholder="Project name"
              className="min-w-40 flex-1 rounded border border-slate-300 px-3 py-2 text-sm"
            />
            <input
              value={projectDescription}
              onChange={(e) => setProjectDescription(e.target.value)}
              placeholder="Description (optional)"
              className="min-w-40 flex-1 rounded border border-slate-300 px-3 py-2 text-sm"
            />
            <select
              value={visibility}
              onChange={(e) => setVisibility(e.target.value as ProjectVisibility)}
              className="rounded border border-slate-300 px-2 py-2 text-sm"
            >
              <option value="PRIVATE">Private</option>
              <option value="WORKSPACE">Workspace-wide</option>
            </select>
            <button
              type="submit"
              disabled={creating}
              className="rounded bg-slate-900 px-3 py-2 text-sm font-medium text-white disabled:opacity-50"
            >
              Create
            </button>
          </div>
        </form>
      )}

      <h2 className="mt-6 mb-2 text-base font-medium">Projects</h2>
      {projectsError ? (
        <p className="text-sm text-red-700">{projectsError}</p>
      ) : projects.length === 0 ? (
        <p className="text-sm text-slate-500">No projects visible to you yet.</p>
      ) : (
        <div className="grid gap-3 sm:grid-cols-2">
          {projects.map((project) => (
            <Link
              key={project.id}
              to={`/workspaces/${wsId}/projects/${project.id}`}
              className="rounded-lg bg-white p-4 shadow-sm ring-1 ring-slate-200 hover:ring-slate-400"
            >
              <div className="flex items-center justify-between gap-2">
                <span className="font-medium text-slate-900">{project.name}</span>
                <span className="rounded bg-slate-100 px-2 py-0.5 text-xs text-slate-700">{project.visibility}</span>
              </div>
              {project.description && <p className="mt-1 text-sm text-slate-500">{project.description}</p>}
              {project.effectiveRole && (
                <p className="mt-1 text-xs text-slate-400">{project.effectiveRole.replace('PROJECT_', '')}</p>
              )}
            </Link>
          ))}
        </div>
      )}

      {canManage && (
        <>
          <div className="mt-8 flex items-center justify-between">
            <h2 className="text-base font-medium">Members</h2>
            <button
              type="button"
              onClick={() => {
                setCreatedLink(null);
                setInviteOpen(true);
              }}
              className="rounded bg-slate-900 px-3 py-1.5 text-sm font-medium text-white"
            >
              Invite member
            </button>
          </div>
          <div className="mt-2 overflow-hidden rounded-lg bg-white shadow-sm ring-1 ring-slate-200">
            {members.map((member) => (
              <div key={member.userId} className="flex items-center justify-between border-b border-slate-100 px-3 py-2 text-sm last:border-0">
                <span>
                  {member.name} <span className="text-slate-400">· {member.email}</span>
                </span>
                <span className="rounded bg-slate-100 px-2 py-0.5 text-xs text-slate-700">
                  {member.role.replace('WORKSPACE_', '')}
                </span>
              </div>
            ))}
            {members.length === 0 && <p className="px-3 py-2 text-sm text-slate-500">No members listed.</p>}
          </div>

          <h2 className="mt-6 mb-2 text-base font-medium">Pending invites</h2>
          <div className="overflow-hidden rounded-lg bg-white shadow-sm ring-1 ring-slate-200">
            {invites
              .filter((invite) => invite.revokedAt === null)
              .map((invite) => (
                <div key={invite.id} className="flex items-center justify-between border-b border-slate-100 px-3 py-2 text-sm last:border-0">
                  <span>
                    {invite.role.replace('WORKSPACE_', '')} · used {invite.usedCount}/{invite.maxUses} · expires{' '}
                    {new Date(invite.expiresAt).toLocaleDateString()}
                  </span>
                  <button
                    type="button"
                    onClick={() => void revoke(invite.id)}
                    className="rounded border border-slate-300 px-2 py-0.5 text-xs hover:bg-slate-50"
                  >
                    Revoke
                  </button>
                </div>
              ))}
            {invites.filter((i) => i.revokedAt === null).length === 0 && (
              <p className="px-3 py-2 text-sm text-slate-500">No active invites.</p>
            )}
          </div>
        </>
      )}

      {inviteOpen && (
        <Modal title="Invite member" onClose={closeInviteModal}>
          {createdLink ? (
            <div>
              <p className="mb-2 text-sm text-slate-600">
                Share this link — it won't be shown again:
              </p>
              <input
                readOnly
                value={createdLink}
                onFocus={(e) => e.target.select()}
                className="w-full rounded border border-slate-300 px-3 py-2 text-sm"
              />
              <div className="mt-3 flex gap-2">
                <button
                  type="button"
                  onClick={copyLink}
                  className="rounded bg-slate-900 px-3 py-2 text-sm font-medium text-white"
                >
                  Copy link
                </button>
                <button
                  type="button"
                  onClick={closeInviteModal}
                  className="rounded border border-slate-300 px-3 py-2 text-sm"
                >
                  Done
                </button>
              </div>
            </div>
          ) : (
            <div>
              <label className="mb-3 block text-sm text-slate-700">
                Role
                <select
                  value={inviteRole}
                  onChange={(e) => setInviteRole(e.target.value as WorkspaceRole)}
                  className="mt-1 w-full rounded border border-slate-300 px-3 py-2"
                >
                  {INVITE_ROLES.map((r) => (
                    <option key={r.value} value={r.value}>
                      {r.label}
                    </option>
                  ))}
                </select>
              </label>
              <div className="flex gap-2">
                <button
                  type="button"
                  onClick={generateInvite}
                  className="rounded bg-slate-900 px-3 py-2 text-sm font-medium text-white"
                >
                  Generate link
                </button>
                <button
                  type="button"
                  onClick={closeInviteModal}
                  className="rounded border border-slate-300 px-3 py-2 text-sm"
                >
                  Cancel
                </button>
              </div>
            </div>
          )}
        </Modal>
      )}
    </main>
  );
}
