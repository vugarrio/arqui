import { createFileRoute, Link } from '@tanstack/react-router'
import { useState } from 'react'
import { useAuthStore, selectIsAuthenticated, selectIsAdmin, selectUserName } from '@/stores/authStore'
import { LoginForm } from '@/features/auth/components/LoginForm'
import { RegisterForm } from '@/features/auth/components/RegisterForm'
import { AuthDebugPanel } from '@/features/auth/components/AuthDebugPanel'
import { Button } from '@/components/ui/button'

type Tab = 'login' | 'register'

function HomePage() {
  const [activeTab, setActiveTab] = useState<Tab>('login')
  const isAuthenticated = useAuthStore(selectIsAuthenticated)
  const isAdmin = useAuthStore(selectIsAdmin)
  const userName = useAuthStore(selectUserName)
  const logout = useAuthStore((s) => s.logout)

  if (isAuthenticated) {
    return (
      <div className="flex flex-col items-center gap-6">
        <div className="text-center">
          <h1 className="text-3xl font-bold tracking-tight">Hola, {userName}</h1>
        </div>
        <div className="flex flex-col items-center gap-2 w-full max-w-xs">
          {isAdmin && (
            <Button asChild className="w-full">
              <Link to="/cms">Ir al panel de administración</Link>
            </Button>
          )}
          <Button variant="outline" className="w-full" onClick={logout}>
            Cerrar sesión
          </Button>
        </div>
        <AuthDebugPanel />
      </div>
    )
  }

  return (
    <>
      <div className="mb-6 text-center">
        <h1 className="text-3xl font-bold tracking-tight">Bienvenido</h1>
        <p className="mt-1 text-muted-foreground">Accede a tu cuenta o créate una nueva.</p>
      </div>

      <div className="w-full max-w-md overflow-hidden rounded-xl bg-card shadow-md">
        <div className="flex border-b">
          <button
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
  )
}

export const Route = createFileRoute('/_public/')({
  component: HomePage,
})
