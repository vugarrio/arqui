import axios from 'axios';

type AuthHandlers = {
  tryRefresh: () => Promise<boolean>;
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

api.interceptors.response.use(
  (response) => response,
  async (error) => {
    const original = error.config;

    if (error.response?.status === 401 && !original._retry) {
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
    }

    return Promise.reject(error);
  }
);

export default api;
