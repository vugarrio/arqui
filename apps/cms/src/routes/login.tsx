import {
  selectIsAdmin,
  selectIsAuthenticated,
  useAuthStore,
} from '@arqui/shared';
import { createFileRoute, useNavigate } from '@tanstack/react-router';
import { useEffect } from 'react';
import { Button } from '@/components/ui/button';
import { LoginForm } from '@/features/auth/components/login-form';

function LoginPage() {
  const navigate = useNavigate();
  const isAuthenticated = useAuthStore(selectIsAuthenticated);
  const isAdmin = useAuthStore(selectIsAdmin);
  const logout = useAuthStore((s) => s.logout);

  useEffect(() => {
    if (isAuthenticated && isAdmin) navigate({ to: '/' });
  }, [isAuthenticated, isAdmin, navigate]);

  return (
    <div className="flex min-h-svh flex-col items-center justify-center bg-muted p-6">
      <div className="w-full max-w-md overflow-hidden rounded-xl bg-card shadow-md">
        <div className="border-b px-6 py-4">
          <h1 className="text-xl font-semibold">ArquiWeb CMS</h1>
          <p className="text-sm text-muted-foreground">
            Panel de administración. Requiere cuenta con rol de administrador.
          </p>
        </div>
        <div className="space-y-4 p-6">
          {isAuthenticated && !isAdmin ? (
            <div className="space-y-3 text-center">
              <p className="text-sm text-destructive">
                Tu cuenta no tiene permisos de administrador.
              </p>
              <Button variant="outline" className="w-full" onClick={logout}>
                Cerrar sesión e iniciar con otra cuenta
              </Button>
            </div>
          ) : (
            <LoginForm />
          )}
          <p className="text-center text-sm text-muted-foreground">
            <a
              href={import.meta.env.VITE_WEB_URL}
              className="font-medium text-primary hover:underline"
            >
              ← Volver a la web
            </a>
          </p>
        </div>
      </div>
    </div>
  );
}

export const Route = createFileRoute('/login')({
  component: LoginPage,
});
