import type {
  AppNotification,
  NotificationPage,
} from '../types/notification.types';
import api from './axios';

// Cliente de notification-ms (campanita web, fase 5) vía gateway. Requiere
// sesión; el interceptor de `api` añade el Bearer. El stream SSE NO vive aquí:
// axios no hace streaming — lo abre useNotificationStream con fetchEventSource.
export const notificationsApi = {
  // No leídas del canal web = status SENT (READ es leída; el micro marca SENT
  // al entregarse el push). Una página, las más recientes primero.
  listWebUnread(userId: string, size = 20) {
    return api
      .get<NotificationPage>('/notifications', {
        params: { userId, channel: 'WEB', status: 'SENT', size },
      })
      .then((r) => r.data);
  },

  markAsRead(id: string) {
    return api
      .patch<AppNotification>(`/notifications/${id}/read`)
      .then((r) => r.data);
  },
};
