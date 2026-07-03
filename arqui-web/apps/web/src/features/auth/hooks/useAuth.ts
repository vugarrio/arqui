import {
  selectIsAdmin,
  selectIsAuthenticated,
  selectUserName,
  useAuthStore,
} from '@arqui/shared';

/**
 * Hook de conveniencia que expone el estado de autenticacion.
 * Usa selectores para evitar re-renders innecesarios.
 */
export function useAuth() {
  const user = useAuthStore((s) => s.user);
  const token = useAuthStore((s) => s.token);
  const loading = useAuthStore((s) => s.loading);
  const error = useAuthStore((s) => s.error);
  const sessionWarning = useAuthStore((s) => s.sessionWarning);
  const sessionSecondsLeft = useAuthStore((s) => s.sessionSecondsLeft);
  const isAuthenticated = useAuthStore(selectIsAuthenticated);
  const isAdmin = useAuthStore(selectIsAdmin);
  const userName = useAuthStore(selectUserName);

  const login = useAuthStore((s) => s.login);
  const register = useAuthStore((s) => s.register);
  const logout = useAuthStore((s) => s.logout);
  const fetchMe = useAuthStore((s) => s.fetchMe);

  return {
    user,
    token,
    loading,
    error,
    sessionWarning,
    sessionSecondsLeft,
    isAuthenticated,
    isAdmin,
    userName,
    login,
    register,
    logout,
    fetchMe,
  };
}
