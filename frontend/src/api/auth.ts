import { request } from './client';
import type { AuthResponse, UserMe } from './types';

export function login(email: string, password: string): Promise<AuthResponse> {
  return request('/auth/login', {
    method: 'POST',
    body: { email, password },
    skipAuthRedirect: true,
  });
}

export function register(name: string, email: string, password: string): Promise<AuthResponse> {
  return request('/auth/register', {
    method: 'POST',
    body: { name, email, password },
    skipAuthRedirect: true,
  });
}

export function me(): Promise<UserMe> {
  return request('/users/me');
}
