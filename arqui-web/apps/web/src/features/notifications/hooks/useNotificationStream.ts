import { selectIsAuthenticated, useAuthStore } from '@arqui/shared';
import type { NotificationEvent } from '@arqui/shared';
import { fetchEventSource } from '@microsoft/fetch-event-source';
import { useQueryClient } from '@tanstack/react-query';
import { useEffect } from 'react';
import { toast } from 'sonner';

/**
 * Abre el stream SSE de notificaciones (vía gateway: /api/notifications/stream)
 * mientras haya sesión. El gateway valida el JWT e inyecta x-user-id: aquí solo
 * viaja Authorization — EventSource nativo no envía cabeceras, por eso el
 * cliente es fetch-based. Cada evento `notification` → toast + invalidación de
 * la lista de la campanita. fetchEventSource reconecta solo con backoff; el
 * catch-up del servidor repone lo perdido y el `id` del evento (id de la
 * notificación) permite deduplicar cuando catch-up y entrega en vivo solapan.
 */
export function useNotificationStream() {
  const isAuthenticated = useAuthStore(selectIsAuthenticated);
  const queryClient = useQueryClient();

  useEffect(() => {
    if (!isAuthenticated) return;

    const controller = new AbortController();
    const seen = new Set<string>();

    void fetchEventSource(
      `${import.meta.env.VITE_API_BASE_URL}/notifications/stream`,
      {
        headers: { Authorization: `Bearer ${localStorage.getItem('token')}` },
        signal: controller.signal,
        // La campanita debe seguir viva en pestañas en background.
        openWhenHidden: true,
        onmessage: (ev) => {
          if (ev.event !== 'notification' || !ev.data) return;
          const notification = JSON.parse(ev.data) as NotificationEvent;
          if (seen.has(notification.id)) return; // catch-up + live pueden solapar
          seen.add(notification.id);
          toast.info(notification.subject || 'Notificación', {
            description: notification.body,
          });
          void queryClient.invalidateQueries({ queryKey: ['notifications'] });
        },
        onerror: () => {
          // Devolver undefined → fetchEventSource aplica su retry con backoff.
          // El retry relee este objeto de opciones, pero headers ya quedó
          // evaluado: si el token caducó y el 401 persiste, la reconexión real
          // llega al cerrar/reabrir sesión (el useEffect se re-ejecuta).
        },
      }
    );

    return () => controller.abort();
  }, [isAuthenticated, queryClient]);
}
