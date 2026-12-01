# Overview — arqui-notification-ms

## Qué es

Microservicio de notificaciones multicanal: recibe peticiones de notificación (unitarias y bulk),
las persiste, y las entrega por el canal que corresponda — **email** (SMTP), **SMS** o
**web en tiempo real** (SSE). Mantiene el estado de cada notificación (enviada, leída, fallida).

Línea "adelantada" del monorepo (Java 25 / Boot 4), junto a los micros nuevos de la tienda.

## Módulos

- `arqui-notification-ms-domain` — agregado `Notification` con VOs (`NotificationId`, `UserId`,
  `RecipientContact`, `NotificationContent`, `NotificationChannel`, `NotificationPriority`,
  `NotificationStatus`) y eventos de dominio in-process (`NotificationSentEvent`, etc.).
- `arqui-notification-ms-application` — casos de uso de creación, envío, lectura y consulta.
- `arqui-notification-ms-infrastructure`:
  - `-rest` — contrato `openapi/notification-api.yaml`, controllers, endpoint SSE
  - `-channels` — un adapter por canal: `EmailOutAdapter`, `SmsOutAdapter`, `WebSseNotificationOutAdapter`
  - `-persistence` — JPA + Liquibase (`notificationdb`)
- `arqui-notification-ms-bootstrap` — arranque (:8082), perfiles (`application-local.yml` apunta a
  mailpit :1025 como SMTP de desarrollo), Virtual Threads.

## Ficheros guía

- Contrato: [`notification-api.yaml`](../arqui-notification-ms-infrastructure/arqui-notification-ms-infrastructure-rest/src/main/resources/openapi/notification-api.yaml)
- Diseño futuro multi-pod: [sse-multipod-fanout.md](sse-multipod-fanout.md) (diseño, no implementado)
