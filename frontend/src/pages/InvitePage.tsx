import { useState } from 'react';
import { useNavigate, useParams } from 'react-router-dom';
import { ApiError } from '../api/client';
import { acceptInvite } from '../api/workspaces';

export default function InvitePage() {
  const { token = '' } = useParams();
  const navigate = useNavigate();
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const join = async () => {
    setError(null);
    setBusy(true);
    try {
      const result = await acceptInvite(token);
      navigate(`/workspaces/${result.workspaceId}`, { replace: true });
    } catch (e) {
      if (e instanceof ApiError) {
        if (e.status === 403) setError('This workspace is suspended. Ask an administrator to restore it.');
        else if (e.status === 409) setError('This invite is no longer available.');
        else if (e.status === 404) setError('This invite is invalid or has expired.');
        else setError(e.message);
      } else {
        setError('Could not join the workspace. Please try again.');
      }
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="flex min-h-screen items-center justify-center bg-slate-100 p-4">
      <div className="w-full max-w-sm rounded-lg bg-white p-6 text-center shadow">
        <h1 className="mb-2 text-xl font-semibold">You've been invited</h1>
        <p className="mb-4 text-sm text-slate-600">Join this workspace to access its projects.</p>
        {error && <p className="mb-3 rounded bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}
        <button
          type="button"
          onClick={join}
          disabled={busy}
          className="w-full rounded bg-slate-900 px-3 py-2 text-sm font-medium text-white disabled:opacity-50"
        >
          {busy ? 'Joining…' : 'Join workspace'}
        </button>
      </div>
    </div>
  );
}
