import {
  selectIsAdmin,
  selectIsAuthenticated,
  selectUserName,
  useAuthStore,
} from '@arqui/shared';
import { Link, useNavigate } from '@tanstack/react-router';
import { ShoppingCart } from 'lucide-react';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { useCartLineCount } from '@/features/cart/hooks/useCart';
import { NotificationBell } from '@/features/notifications/components/notification-bell';

export function PublicHeader() {
  const isAuthenticated = useAuthStore(selectIsAuthenticated);
  const isAdmin = useAuthStore(selectIsAdmin);
  const userName = useAuthStore(selectUserName);
  const logout = useAuthStore((s) => s.logout);
  const cartLineCount = useCartLineCount();
  const navigate = useNavigate();

  function handleLogout() {
    logout();
    navigate({ to: '/' });
  }

  return (
    <header className="flex h-14 items-center justify-between border-b bg-sidebar px-6">
      <div className="flex items-center gap-8">
        <Link to="/" className="text-lg font-bold text-sidebar-foreground">
          ArquiWeb
        </Link>
        <nav className="flex items-center gap-1">
          <Link
            to="/"
            className="rounded-md px-3 py-1.5 text-sm text-sidebar-foreground/70 hover:bg-sidebar-accent hover:text-sidebar-foreground transition-colors"
            activeProps={{
              className: 'bg-sidebar-accent text-sidebar-foreground',
            }}
          >
            Inicio
          </Link>
          <Link
            to="/catalog"
            className="rounded-md px-3 py-1.5 text-sm text-sidebar-foreground/70 hover:bg-sidebar-accent hover:text-sidebar-foreground transition-colors"
            activeProps={{
              className: 'bg-sidebar-accent text-sidebar-foreground',
            }}
          >
            Catálogo
          </Link>
          {/* El CMS es una app independiente (apps/cms): enlace externo, no ruta interna */}
          {isAdmin && (
            <a
              href={import.meta.env.VITE_CMS_URL}
              className="rounded-md px-3 py-1.5 text-sm text-sidebar-foreground/70 hover:bg-sidebar-accent hover:text-sidebar-foreground transition-colors"
            >
              CMS
            </a>
          )}
        </nav>
      </div>

      <div className="flex items-center gap-3">
        {isAuthenticated ? (
          <>
            <NotificationBell />
            <Link
              to="/cart"
              className="relative rounded-md p-2 text-sidebar-foreground/70 hover:bg-sidebar-accent hover:text-sidebar-foreground transition-colors"
              aria-label="Ver carrito"
            >
              <ShoppingCart className="h-5 w-5" />
              {cartLineCount > 0 && (
                <Badge className="absolute -right-1 -top-1 h-4 min-w-4 justify-center rounded-full px-1 text-[10px]">
                  {cartLineCount}
                </Badge>
              )}
            </Link>
            <Link
              to="/orders"
              className="rounded-md px-3 py-1.5 text-sm text-sidebar-foreground/70 hover:bg-sidebar-accent hover:text-sidebar-foreground transition-colors"
            >
              Mis pedidos
            </Link>
            <span className="text-sm text-sidebar-foreground/70">
              {userName}
            </span>
            <Button
              variant="outline"
              size="sm"
              onClick={handleLogout}
              className="border-sidebar-border text-sidebar-foreground hover:bg-sidebar-accent bg-transparent"
            >
              Cerrar sesión
            </Button>
          </>
        ) : (
          <Button asChild size="sm">
            <Link to="/">Iniciar sesión</Link>
          </Button>
        )}
      </div>
    </header>
  );
}
