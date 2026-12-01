import axios from 'axios';

type AuthHandlers = {
  tryRefresh: () => Promise<boolean>;
  /** Se invoca cuando el 401 ya no es recuperable (refresh agotado o fallido). */
  onSessionExpired?: () => void;
};

let authHandlers: AuthHandlers | null = null;

export function setAuthHandlers(handlers: AuthHandlers) {
  authHandlers = handlers;
}

export const api = axios.create({
  baseURL: import.meta.env.VITE_API_BASE_URL,
  headers: { 'Content-Type': 'application/json' },
});

api.interceptors.request.use((config) => {
  const token = localStorage.getItem('token');
  if (token) config.headers.Authorization = `Bearer ${token}`;
  return config;
});

// Una sola llamada a /auth/refresh aunque fallen varias peticiones simultáneas
let refreshPromise: Promise<boolean> | null = null;

// Los endpoints de auth NO pasan por el ciclo de refresh: un 401 de /auth/refresh
// significa que la sesión murió, no que haya que refrescar otra vez (si no, la
// propia petición de refresh se queda esperando a la promesa que la contiene).
const AUTH_PATHS = ['/auth/login', '/auth/register', '/auth/refresh'];
function isAuthRequest(url?: string): boolean {
  return !!url && AUTH_PATHS.some((path) => url.includes(path));
}

api.interceptors.response.use(
  (response) => response,
  async (error) => {
    const original = error.config;

    if (
      error.response?.status === 401 &&
      original &&
      !original._retry &&
      !isAuthRequest(original.url)
    ) {
      original._retry = true;

      try {
        if (!refreshPromise) {
          refreshPromise = (
            authHandlers?.tryRefresh() ?? Promise.resolve(false)
          ).finally(() => {
            refreshPromise = null;
          });
        }

        const refreshed = await refreshPromise;
        if (refreshed) {
          original.headers.Authorization = `Bearer ${localStorage.getItem('token')}`;
          return api(original);
        }
      } catch {
        // tryRefresh ya hizo logout internamente
      }

      sessionStorage.setItem('redirectAfterLogin', window.location.pathname);
      authHandlers?.onSessionExpired?.();
    }

    return Promise.reject(error);
  }
);

export default api;
