import type { ErrorResponse } from './types';

const TOKEN_KEY = 'collabflow.token';

export function getToken(): string | null {
  return localStorage.getItem(TOKEN_KEY);
}

export function setToken(token: string): void {
  localStorage.setItem(TOKEN_KEY, token);
}

export function clearToken(): void {
  localStorage.removeItem(TOKEN_KEY);
}

export class ApiError extends Error {
  status: number;
  retryAfter: number | null;
  fieldErrors: Record<string, string> | null;

  constructor(status: number, message: string, retryAfter: number | null, fieldErrors: Record<string, string> | null) {
    super(message);
    this.status = status;
    this.retryAfter = retryAfter;
    this.fieldErrors = fieldErrors;
  }
}

interface RequestOptions {
  method?: string;
  body?: unknown;
  /** Login/register return 401 for bad credentials; don't bounce those to /login. */
  skipAuthRedirect?: boolean;
}

function loginRedirect(): void {
  const path = window.location.pathname + window.location.search;
  if (path.startsWith('/login') || path.startsWith('/register')) return;
  const next = path.startsWith('/') && !path.startsWith('//') ? encodeURIComponent(path) : '';
  window.location.assign(next ? `/login?next=${next}` : '/login');
}

export async function request<T>(path: string, options: RequestOptions = {}): Promise<T> {
  const headers: Record<string, string> = {};
  if (options.body !== undefined) headers['Content-Type'] = 'application/json';
  const token = getToken();
  if (token) headers.Authorization = `Bearer ${token}`;

  const response = await fetch(path, {
    method: options.method ?? 'GET',
    headers,
    body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
  });

  const text = await response.text();
  const payload = text ? (JSON.parse(text) as unknown) : null;

  if (!response.ok) {
    const err = payload as Partial<ErrorResponse> | null;
    const retryHeader = response.headers.get('Retry-After');
    const retryAfter = retryHeader ? Number.parseInt(retryHeader, 10) : null;
    if (response.status === 401 && !options.skipAuthRedirect) {
      clearToken();
      loginRedirect();
    }
    throw new ApiError(
      response.status,
      err?.message ?? response.statusText,
      Number.isNaN(retryAfter) ? null : retryAfter,
      err?.fieldErrors ?? null,
    );
  }

  return payload as T;
}
