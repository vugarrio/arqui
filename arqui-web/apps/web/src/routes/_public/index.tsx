import {
  selectIsAdmin,
  selectIsAuthenticated,
  selectUserName,
  useAuthStore,
} from '@arqui/shared';
import { createFileRoute } from '@tanstack/react-router';
import { useState } from 'react';
import { Button } from '@/components/ui/button';
import { AuthDebugPanel } from '@/features/auth/components/auth-debug-panel';
import { LoginForm } from '@/features/auth/components/login-form';
import { RegisterForm } from '@/features/auth/components/register-form';

type Tab = 'login' | 'register';

function HomePage() {
  const [activeTab, setActiveTab] = useState<Tab>('login');
  const isAuthenticated = useAuthStore(selectIsAuthenticated);
  const isAdmin = useAuthStore(selectIsAdmin);
  const userName = useAuthStore(selectUserName);
  const logout = useAuthStore((s) => s.logout);

  if (isAuthenticated) {
    return (
      <div className="flex flex-col items-center gap-6">
        <div className="text-center">
          <h1 className="text-3xl font-bold tracking-tight">
            Hola, {userName}
          </h1>
        </div>
        <div className="flex flex-col items-center gap-2 w-full max-w-xs">
          {isAdmin && (
            <Button asChild className="w-full">
              {/* El CMS es una app independiente (apps/cms): enlace externo, no ruta interna */}
              <a href={import.meta.env.VITE_CMS_URL}>
                Ir al panel de administración
              </a>
            </Button>
          )}
          <Button variant="outline" className="w-full" onClick={logout}>
            Cerrar sesión
          </Button>
        </div>
        {import.meta.env.DEV && <AuthDebugPanel />}
      </div>
    );
  }

  return (
    <>
      <div className="mb-6 text-center">
        <h1 className="text-3xl font-bold tracking-tight">Bienvenido</h1>
        <p className="mt-1 text-muted-foreground">
          Accede a tu cuenta o créate una nueva.
        </p>
      </div>

      <div className="w-full max-w-md overflow-hidden rounded-xl bg-card shadow-md">
        <div className="flex border-b">
          <button
            type="button"
            onClick={() => setActiveTab('login')}
            className={`flex-1 py-3 text-sm font-medium transition-colors ${
              activeTab === 'login'
                ? 'border-b-2 border-primary text-primary'
                : 'text-muted-foreground hover:text-foreground'
            }`}
          >
            Iniciar sesión
          </button>
          <button
            type="button"
            onClick={() => setActiveTab('register')}
            className={`flex-1 py-3 text-sm font-medium transition-colors ${
              activeTab === 'register'
                ? 'border-b-2 border-primary text-primary'
                : 'text-muted-foreground hover:text-foreground'
            }`}
          >
            Registrarse
          </button>
        </div>
        <div className="p-6">
          {activeTab === 'login' ? <LoginForm /> : <RegisterForm />}
        </div>
      </div>
    </>
  );
}

export const Route = createFileRoute('/_public/')({
  component: HomePage,
});
