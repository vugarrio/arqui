// Tipos de notification-ms (fase 5: push web SSE + campanita).
// Reflejo del OpenAPI del micro (notification-api.yaml): NotificationResponse
// y NotificationPageResponse — la página usa `content`, como el resto de micros.

export type NotificationChannel = 'EMAIL' | 'SMS' | 'WEB';
export type NotificationStatus = 'PENDING' | 'SENT' | 'FAILED' | 'READ';
export type NotificationPriority = 'CRITICAL' | 'HIGH' | 'NORMAL' | 'LOW';

export interface AppNotification {
  id: string;
  userId: string;
  channel: NotificationChannel;
  status: NotificationStatus;
  priority: NotificationPriority;
  subject: string | null;
  body: string;
  recipientContact: string;
  createdAt: string;
  sentAt: string | null;
  readAt: string | null;
}

export interface NotificationPage {
  content: AppNotification[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

/**
 * Payload del evento SSE `notification` (lo construye SseEventPayloads en el
 * micro; formato compartido por la entrega local y el fanout Redis).
 * El `subject` viaja como cadena vacía cuando la notificación no tiene asunto.
 */
export interface NotificationEvent {
  id: string;
  userId: string;
  channel: string;
  priority: string;
  subject: string;
  body: string;
}
