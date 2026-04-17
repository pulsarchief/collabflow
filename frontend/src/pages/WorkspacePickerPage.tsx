import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { Link } from 'react-router-dom';
import { ApiError } from '../api/client';
import { createWorkspace, listWorkspaces } from '../api/workspaces';
import type { Workspace } from '../api/types';
import { useToast } from '../state/Toast';

export default function WorkspacePickerPage() {
  const toast = useToast();
  const [workspaces, setWorkspaces] = useState<Workspace[]>([]);
  const [loading, setLoading] = useState(true);
  const [name, setName] = useState('');
  const [busy, setBusy] = useState(false);

  const load = async () => {
    try {
      setWorkspaces(await listWorkspaces());
    } catch (e) {
      toast(e instanceof ApiError ? e.message : 'Could not load workspaces.', 'error');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    void load();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    setBusy(true);
    try {
      await createWorkspace(name.trim());
      setName('');
      toast('Workspace created.', 'success');
      await load();
    } catch (e) {
      toast(e instanceof ApiError ? e.message : 'Could not create workspace.', 'error');
    } finally {
      setBusy(false);
    }
  };

  return (
    <main className="mx-auto max-w-3xl p-4">
      <h1 className="mb-4 text-xl font-semibold">Your workspaces</h1>

      <form onSubmit={submit} className="mb-6 flex gap-2 rounded-lg bg-white p-3 shadow-sm ring-1 ring-slate-200">
        <input
          required
          value={name}
          onChange={(e) => setName(e.target.value)}
          placeholder="New workspace name"
          className="flex-1 rounded border border-slate-300 px-3 py-2 text-sm"
        />
        <button
          type="submit"
          disabled={busy}
          className="rounded bg-slate-900 px-3 py-2 text-sm font-medium text-white disabled:opacity-50"
        >
          Create workspace
        </button>
      </form>

      {loading ? (
        <p className="text-sm text-slate-500">Loading…</p>
      ) : workspaces.length === 0 ? (
        <p className="text-sm text-slate-500">You don't belong to any workspace yet. Create one above.</p>
      ) : (
        <div className="grid gap-3 sm:grid-cols-2">
          {workspaces.map((ws) => (
            <Link
              key={ws.id}
              to={`/workspaces/${ws.id}`}
              className="rounded-lg bg-white p-4 shadow-sm ring-1 ring-slate-200 hover:ring-slate-400"
            >
              <div className="flex items-center justify-between gap-2">
                <span className="font-medium text-slate-900">{ws.name}</span>
                <span
                  className={`rounded px-2 py-0.5 text-xs font-medium ${
                    ws.status === 'ACTIVE' ? 'bg-green-100 text-green-800' : 'bg-red-100 text-red-800'
                  }`}
                >
                  {ws.status}
                </span>
              </div>
              <p className="mt-1 text-sm text-slate-500">{ws.role.replace('WORKSPACE_', '')}</p>
            </Link>
          ))}
        </div>
      )}
    </main>
  );
}
