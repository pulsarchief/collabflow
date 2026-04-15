import { Link, useNavigate } from 'react-router-dom';
import { useAuth } from '../state/AuthContext';

export default function Header() {
  const { token, user, logout } = useAuth();
  const navigate = useNavigate();

  if (!token) return null;

  const signOut = () => {
    logout();
    navigate('/login');
  };

  return (
    <header className="flex items-center gap-3 border-b border-slate-200 bg-white px-4 py-2">
      <Link to="/" className="text-sm font-semibold text-slate-900">
        CollabFlow
      </Link>
      <span className="flex-1" />
      {user && (
        <>
          <span className="text-sm text-slate-600">{user.email}</span>
          {user.platformRole !== 'USER' && (
            <span className="rounded bg-amber-100 px-2 py-0.5 text-xs font-medium text-amber-800">
              {user.platformRole}
            </span>
          )}
          {user.platformRole !== 'USER' && (
            <Link to="/admin" className="text-sm text-sky-700 hover:underline">
              Admin
            </Link>
          )}
        </>
      )}
      <button
        type="button"
        onClick={signOut}
        className="rounded border border-slate-300 px-2 py-1 text-sm text-slate-700 hover:bg-slate-50"
      >
        Sign out
      </button>
    </header>
  );
}
