import { useEffect, useState } from 'react';
import type { FormEvent } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router-dom';
import { ApiError } from '../api/client';
import { useAuth } from '../state/AuthContext';

function safeNext(raw: string | null): string {
  return raw && raw.startsWith('/') && !raw.startsWith('//') ? raw : '/';
}

export default function RegisterPage() {
  const { register } = useAuth();
  const navigate = useNavigate();
  const [params] = useSearchParams();
  const [name, setName] = useState('');
  const [email, setEmail] = useState('');
  const [password, setPassword] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [retryIn, setRetryIn] = useState<number | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (retryIn === null || retryIn <= 0) return;
    const timer = window.setTimeout(() => setRetryIn((s) => (s === null ? null : s - 1)), 1000);
    return () => window.clearTimeout(timer);
  }, [retryIn]);

  const submit = async (event: FormEvent) => {
    event.preventDefault();
    setError(null);
    setRetryIn(null);
    setBusy(true);
    try {
      await register(name.trim(), email.trim(), password);
      navigate(safeNext(params.get('next')), { replace: true });
    } catch (e) {
      if (e instanceof ApiError) {
        if (e.status === 429) {
          setRetryIn(e.retryAfter ?? 60);
          setError('Too many attempts. Please wait before trying again.');
        } else if (e.status === 409) {
          setError('Registration could not be completed.');
        } else if (e.fieldErrors) {
          setError(Object.values(e.fieldErrors).join(' '));
        } else {
          setError(e.message);
        }
      } else {
        setError('Could not register. Please try again.');
      }
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="flex min-h-screen items-center justify-center bg-slate-100 p-4">
      <form onSubmit={submit} className="w-full max-w-sm rounded-lg bg-white p-6 shadow">
        <h1 className="mb-4 text-xl font-semibold">Create your account</h1>
        {error && (
          <p className="mb-3 rounded bg-red-50 px-3 py-2 text-sm text-red-700">
            {error}
            {retryIn !== null && retryIn > 0 ? ` Try again in ${retryIn}s.` : ''}
          </p>
        )}
        <label className="mb-3 block text-sm text-slate-700">
          Name
          <input
            id="register-name"
            name="name"
            type="text"
            autoComplete="name"
            required
            value={name}
            onChange={(e) => setName(e.target.value)}
            className="mt-1 w-full rounded border border-slate-300 px-3 py-2"
          />
        </label>
        <label className="mb-3 block text-sm text-slate-700">
          Email
          <input
            id="register-email"
            name="email"
            type="email"
            autoComplete="email"
            required
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            className="mt-1 w-full rounded border border-slate-300 px-3 py-2"
          />
        </label>
        <label className="mb-4 block text-sm text-slate-700">
          Password
          <input
            id="register-password"
            name="password"
            type="password"
            autoComplete="new-password"
            required
            minLength={8}
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            className="mt-1 w-full rounded border border-slate-300 px-3 py-2"
          />
        </label>
        <button
          type="submit"
          disabled={busy || (retryIn !== null && retryIn > 0)}
          className="w-full rounded bg-slate-900 px-3 py-2 text-sm font-medium text-white disabled:opacity-50"
        >
          {busy ? 'Creating account…' : 'Register'}
        </button>
        <p className="mt-3 text-sm text-slate-600">
          Already have an account?{' '}
          <Link to="/login" className="text-sky-700 hover:underline">
            Sign in
          </Link>
        </p>
      </form>
    </div>
  );
}
