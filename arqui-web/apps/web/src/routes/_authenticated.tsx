import { useAuthStore } from '@arqui/shared';
import { createFileRoute, Outlet, redirect } from '@tanstack/react-router';
import { PublicHeader } from '@/components/layout/public-header';

// Guard de la web pública: exige sesión (carrito/checkout/pedidos son
// ROLE_USER). A diferencia del CMS no exige rol de admin. El backend
// (order-ms) revalida el JWT igualmente — esto es solo UX de redirección,
// no la frontera de seguridad real.
export const Route = createFileRoute('/_authenticated')({
  beforeLoad: ({ location }) => {
    const { token } = useAuthStore.getState();
    if (!token) {
      sessionStorage.setItem('redirectAfterLogin', location.pathname);
      throw redirect({ to: '/' });
    }
  },
  component: AuthenticatedLayout,
});

function AuthenticatedLayout() {
  return (
    <div className="flex min-h-svh flex-col bg-muted">
      <PublicHeader />
      <main className="flex flex-1 flex-col items-center p-6">
        <Outlet />
      </main>
    </div>
  );
}
