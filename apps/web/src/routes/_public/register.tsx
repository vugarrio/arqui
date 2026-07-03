import { selectIsAuthenticated, useAuthStore } from '@arqui/shared';
import { createFileRoute, Link, useNavigate } from '@tanstack/react-router';
import { useEffect } from 'react';
import { RegisterForm } from '@/features/auth/components/register-form';

function RegisterPage() {
  const navigate = useNavigate();
  const isAuthenticated = useAuthStore(selectIsAuthenticated);

  useEffect(() => {
    if (isAuthenticated) navigate({ to: '/' });
  }, [isAuthenticated, navigate]);

  return (
    <div className="w-full max-w-md overflow-hidden rounded-xl bg-card shadow-md">
      <div className="border-b px-6 py-4">
        <h1 className="text-xl font-semibold">Crear cuenta</h1>
        <p className="text-sm text-muted-foreground">
          Regístrate para acceder a ArquiWeb
        </p>
      </div>
      <div className="space-y-4 p-6">
        <RegisterForm />
        <p className="text-center text-sm text-muted-foreground">
          ¿Ya tienes cuenta?{' '}
          <Link to="/" className="font-medium text-primary hover:underline">
            Inicia sesión
          </Link>
        </p>
      </div>
    </div>
  );
}

export const Route = createFileRoute('/_public/register')({
  component: RegisterPage,
});
