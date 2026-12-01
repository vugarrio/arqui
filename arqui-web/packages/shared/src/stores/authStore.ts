import { create } from 'zustand';
import { authApi } from '../api/auth.api';
import type { LoginRequest, RegisterRequest, User } from '../types/auth.types';

function decodeTokenPayload(token: string): Record<string, unknown> {
  try {
    return JSON.parse(atob(token.split('.')[1]));
  } catch {
    return {};
  }
}

function tokenSecondsLeft(token: string): number {
  const payload = decodeTokenPayload(token);
  const exp = payload.exp;
  if (typeof exp !== 'number') return 0;
  return exp - Math.floor(Date.now() / 1000);
}

interface AuthState {
  user: User | null;
  token: string | null;
  refreshToken: string | null;
  loading: boolean;
  error: string | null;
  sessionWarning: boolean;
  sessionSecondsLeft: number;

  // Actions
  login: (data: LoginRequest) => Promise<void>;
  register: (data: RegisterRequest) => Promise<void>;
  fetchMe: () => Promise<void>;
  logout: () => void;
  tryRefresh: () => Promise<boolean>;
  startExpirationWatch: () => void;
  stopExpirationWatch: () => void;
}

/**
 * Roles decodificados del claim `roles` del JWT (el backend los emite con prefijo ROLE_).
 * Permite validar permisos de forma síncrona (guards del router, beforeLoad)
 * sin esperar al fetchMe() asíncrono.
 */
export function rolesFromToken(token: string | null): string[] {
  if (!token) return [];
  const roles = decodeTokenPayload(token).roles;
  return Array.isArray(roles)
    ? roles.filter((r): r is string => typeof r === 'string')
    : [];
}

// Helpers computados fuera del store (selectors puros)
export const selectIsAuthenticated = (s: AuthState) => !!s.token;
export const selectIsAdmin = (s: AuthState) =>
  s.user?.roles?.includes('ROLE_ADMIN') ??
  rolesFromToken(s.token).includes('ROLE_ADMIN');
export const selectUserName = (s: AuthState) => {
  if (!s.user) return '';
  return `${s.user.firstName} ${s.user.lastName}`.trim();
};

let expirationTimer: ReturnType<typeof setInterval> | null = null;

// Un único refresh en vuelo: el watcher de expiración corre cada segundo y sin
// esta guarda dispararía un POST /auth/refresh por tick mientras el anterior
// sigue pendiente.
let refreshInFlight: Promise<boolean> | null = null;

export const useAuthStore = create<AuthState>()((set, get) => ({
  user: null,
  token: localStorage.getItem('token'),
  refreshToken: localStorage.getItem('refreshToken'),
  loading: false,
  error: null,
  sessionWarning: false,
  sessionSecondsLeft: 0,

  async login(data: LoginRequest) {
    set({ loading: true, error: null });
    try {
      const response = await authApi.login(data);
      localStorage.setItem('token', response.token);
      localStorage.setItem('refreshToken', response.refreshToken);
      set({ token: response.token, refreshToken: response.refreshToken });
      await get().fetchMe();
      get().startExpirationWatch();
    } catch (e: unknown) {
      const message =
        (e as { response?: { data?: { message?: string } } })?.response?.data
          ?.message ?? 'Error al iniciar sesion';
      set({ error: message });
      throw e;
    } finally {
      set({ loading: false });
    }
  },

  async register(data: RegisterRequest) {
    set({ loading: true, error: null });
    try {
      const response = await authApi.register(data);
      localStorage.setItem('token', response.token);
      localStorage.setItem('refreshToken', response.refreshToken);
      set({ token: response.token, refreshToken: response.refreshToken });
      await get().fetchMe();
      get().startExpirationWatch();
    } catch (e: unknown) {
      const message =
        (e as { response?: { data?: { message?: string } } })?.response?.data
          ?.message ?? 'Error al registrarse';
      set({ error: message });
      throw e;
    } finally {
      set({ loading: false });
    }
  },

  async fetchMe() {
    try {
      const user = await authApi.getMe();
      set({ user });
    } catch {
      // Si el token ya no es valido, el interceptor de Axios lo maneja (401 -> refresh -> logout)
    }
  },

  logout() {
    get().stopExpirationWatch();
    localStorage.removeItem('token');
    localStorage.removeItem('refreshToken');
    set({ user: null, token: null, refreshToken: null });
  },

  async tryRefresh(): Promise<boolean> {
    if (refreshInFlight) return refreshInFlight;

    const { refreshToken } = get();
    if (!refreshToken) {
      // Token caducado y sin refresh token: la sesión terminó, no hay nada que
      // reintentar. Sin el logout el watcher seguiría girando indefinidamente.
      get().logout();
      return false;
    }

    refreshInFlight = (async () => {
      try {
        const response = await authApi.refresh(refreshToken);
        localStorage.setItem('token', response.token);
        localStorage.setItem('refreshToken', response.refreshToken);
        set({
          token: response.token,
          refreshToken: response.refreshToken,
          sessionWarning: false,
        });
        return true;
      } catch {
        get().logout();
        return false;
      }
    })().finally(() => {
      refreshInFlight = null;
    });

    return refreshInFlight;
  },

  startExpirationWatch() {
    get().stopExpirationWatch();
    expirationTimer = setInterval(async () => {
      const { token } = get();
      if (!token) return;
      const secondsLeft = tokenSecondsLeft(token);
      set({ sessionSecondsLeft: Math.max(0, secondsLeft) });
      if (secondsLeft <= 0) {
        await get().tryRefresh();
      } else if (secondsLeft < 300) {
        set({ sessionWarning: true });
      }
    }, 1_000);
  },

  stopExpirationWatch() {
    if (expirationTimer !== null) {
      clearInterval(expirationTimer);
      expirationTimer = null;
    }
    set({ sessionWarning: false, sessionSecondsLeft: 0 });
  },
}));

// Hooks de conveniencia para los selectors computados
export function useIsAuthenticated() {
  return useAuthStore(selectIsAuthenticated);
}

export function useIsAdmin() {
  return useAuthStore(selectIsAdmin);
}

export function useUserName() {
  return useAuthStore(selectUserName);
}

// Getters de estado sincronos para uso fuera de React (beforeLoad del router, interceptores)
export const authGetters = {
  get isAuthenticated() {
    return selectIsAuthenticated(useAuthStore.getState());
  },
  get isAdmin() {
    return selectIsAdmin(useAuthStore.getState());
  },
  get userName() {
    return selectUserName(useAuthStore.getState());
  },
};
