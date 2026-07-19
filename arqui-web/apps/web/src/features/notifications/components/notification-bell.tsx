import { Bell } from 'lucide-react';
import { useEffect, useRef, useState } from 'react';
import { Badge } from '@/components/ui/badge';
import { useMarkAsRead, useUnreadNotifications } from '../hooks/useNotifications';

// Campanita del header (fase 5): contador de no leídas + panel desplegable.
// Mismo lenguaje visual que el carrito; panel propio porque las deps no traen
// un dropdown de radix. Marcar como leída invalida la query y baja el contador.
export function NotificationBell() {
  const [open, setOpen] = useState(false);
  const panelRef = useRef<HTMLDivElement>(null);
  const { data } = useUnreadNotifications();
  const markAsRead = useMarkAsRead();
  const unread = data?.content ?? [];
  // El total real de no leídas: la lista es una página (size 20), el badge no.
  const unreadCount = data?.totalElements ?? 0;

  useEffect(() => {
    if (!open) return;
    function onClickOutside(e: MouseEvent) {
      if (panelRef.current && !panelRef.current.contains(e.target as Node)) {
        setOpen(false);
      }
    }
    document.addEventListener('mousedown', onClickOutside);
    return () => document.removeEventListener('mousedown', onClickOutside);
  }, [open]);

  return (
    <div className="relative" ref={panelRef}>
      <button
        type="button"
        onClick={() => setOpen((v) => !v)}
        className="relative rounded-md p-2 text-sidebar-foreground/70 hover:bg-sidebar-accent hover:text-sidebar-foreground transition-colors"
        aria-label="Notificaciones"
      >
        <Bell className="h-5 w-5" />
        {unreadCount > 0 && (
          <Badge className="absolute -right-1 -top-1 h-4 min-w-4 justify-center rounded-full px-1 text-[10px]">
            {unreadCount}
          </Badge>
        )}
      </button>
      {open && (
        <div className="absolute right-0 top-full z-50 mt-2 w-80 rounded-md border bg-popover p-2 shadow-md">
          {unread.length === 0 ? (
            <p className="px-2 py-4 text-center text-sm text-muted-foreground">
              No tienes notificaciones pendientes
            </p>
          ) : (
            <ul className="max-h-96 overflow-y-auto">
              {unread.map((n) => (
                <li key={n.id}>
                  <button
                    type="button"
                    onClick={() => markAsRead.mutate(n.id)}
                    className="w-full rounded-sm px-2 py-2 text-left hover:bg-accent"
                  >
                    <p className="text-sm font-medium">{n.subject}</p>
                    <p className="text-xs text-muted-foreground">{n.body}</p>
                  </button>
                </li>
              ))}
            </ul>
          )}
        </div>
      )}
    </div>
  );
}
