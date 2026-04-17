import { createContext, useCallback, useContext, useEffect, useState } from 'react';
import type { ReactNode } from 'react';
import { login as apiLogin, me, register as apiRegister } from '../api/auth';
import { clearToken, getToken, setToken } from '../api/client';
import type { AuthResponse, UserMe } from '../api/types';

interface AuthState {
  token: string | null;
  user: UserMe | null;
  loading: boolean;
  login: (email: string, password: string) => Promise<AuthResponse>;
  register: (name: string, email: string, password: string) => Promise<AuthResponse>;
  logout: () => void;
  refresh: () => Promise<void>;
}

const AuthContext = createContext<AuthState | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [token, setTokenState] = useState<string | null>(() => getToken());
  const [user, setUser] = useState<UserMe | null>(null);
  const [loading, setLoading] = useState<boolean>(() => getToken() !== null);

  const refresh = useCallback(async () => {
    const profile = await me();
    setUser(profile);
  }, []);

  useEffect(() => {
    if (!token) {
      setUser(null);
      setLoading(false);
      return;
    }
    let cancelled = false;
    setLoading(true);
    me()
      .then((profile) => {
        if (!cancelled) setUser(profile);
      })
      .catch(() => {
        if (!cancelled) setUser(null);
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [token]);

  const applyAuth = useCallback(async (response: AuthResponse): Promise<AuthResponse> => {
    setToken(response.token);
    setTokenState(response.token);
    try {
      setUser(await me());
    } catch {
      // The effect will retry hydration once the token state settles.
    }
    return response;
  }, []);

  const login = useCallback(
    async (email: string, password: string) => applyAuth(await apiLogin(email, password)),
    [applyAuth],
  );

  const register = useCallback(
    async (name: string, email: string, password: string) =>
      applyAuth(await apiRegister(name, email, password)),
    [applyAuth],
  );

  const logout = useCallback(() => {
    clearToken();
    setTokenState(null);
    setUser(null);
  }, []);

  return (
    <AuthContext.Provider value={{ token, user, loading, login, register, logout, refresh }}>
      {children}
    </AuthContext.Provider>
  );
}

export function useAuth(): AuthState {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error('useAuth must be used inside AuthProvider');
  return ctx;
}
