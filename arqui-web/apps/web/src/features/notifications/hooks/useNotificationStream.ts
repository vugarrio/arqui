import { selectIsAuthenticated, useAuthStore } from '@arqui/shared';
import type { NotificationEvent } from '@arqui/shared';
import { fetchEventSource } from '@microsoft/fetch-event-source';
import { useQueryClient } from '@tanstack/react-query';
import { useEffect, useRef, useState } from 'react';
import { toast } from 'sonner';

const RECONNECT_DELAY_MS = 3000;

/**
 * Abre el stream SSE de notificaciones (vía gateway: /api/notifications/stream)
 * mientras haya sesión. Solo viaja Authorization: el gateway valida el JWT en el
 * edge y notification-ms lo re-valida y saca la identidad del `sub` (la cabecera
 * x-user-id que añade el gateway es solo traza para los logs, nunca entrada).
 * EventSource nativo no envía cabeceras, por eso el cliente es fetch-based.
 * Cada evento `notification` → toast + invalidación de la lista de la campanita.
 *
 * Reconexión: NO se usa el retry interno de fetchEventSource porque reutiliza
 * el header Authorization ya evaluado — con el token refrescado por axios, el
 * retry interno se quedaría en bucle de 401 con el token caducado. En su lugar,
 * cada error corta el stream y reabre desde el efecto (retryKey), releyendo el
 * token vigente de localStorage. El catch-up del servidor repone lo perdido y
 * `seen` (a nivel de componente) deduplica los toasts entre reconexiones.
 */
export function useNotificationStream() {
  const isAuthenticated = useAuthStore(selectIsAuthenticated);
  const queryClient = useQueryClient();
  const [retryKey, setRetryKey] = useState(0);
  const seenRef = useRef(new Set<string>());

  useEffect(() => {
    if (!isAuthenticated) return;

    const controller = new AbortController();
    const seen = seenRef.current;
    let retryTimer: number | undefined;

    fetchEventSource(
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
        onerror: (err) => {
          // Lanzar corta el retry interno (header caducado); la reconexión real
          // la hace el catch de abajo re-ejecutando el efecto con token fresco.
          throw err instanceof Error ? err : new Error('sse-error');
        },
      }
    ).catch(() => {
      if (controller.signal.aborted) return; // desmontaje o logout: no reabrir
      retryTimer = window.setTimeout(
        () => setRetryKey((k) => k + 1),
        RECONNECT_DELAY_MS
      );
    });

    return () => {
      controller.abort();
      window.clearTimeout(retryTimer);
    };
  }, [isAuthenticated, queryClient, retryKey]);
}
