# AGENTS.md — arqui-notification-ms

Microservicio de notificaciones multicanal: email, SMS y web en tiempo real (SSE).
**Stack:** Java 25 · Spring Boot 4.0.x · Maven multi-módulo · paquetes `es.ugarrio.arqui.notification`.
Convenciones comunes del monorepo: [../docs/conventions.md](../docs/conventions.md) (no se repiten aquí).

## Módulos

| Módulo | Qué contiene |
|---|---|
| `arqui-notification-ms-domain` | Java puro: `Notification`, VOs, estados, eventos de dominio |
| `arqui-notification-ms-application` | casos de uso de envío/lectura |
| `arqui-notification-ms-infrastructure` | 4 submódulos: `-rest` (OpenAPI + SSE), `-channels` (email/sms/web), `-persistence` (Spring Data JDBC), `-messaging` (consumer de `arqui.order.events` + adapter REST UserDirectory, fase 3) |
| `arqui-notification-ms-bootstrap` | arranque, `application*.yml` (:8082, SMTP local mailpit :1025) |

## Contexto por tarea

- Qué es y cómo se organiza → [docs/overview.md](docs/overview.md)
- Reglas por capa y flujo SSE actual → [docs/architecture.md](docs/architecture.md)
- Decisiones activas → [docs/decisions.md](docs/decisions.md)
- Qué expone / qué consume → [docs/dependencies.md](docs/dependencies.md)
- Contrato REST + canal SSE → [docs/api-contracts.md](docs/api-contracts.md)
- SSE, métricas y límites actuales → [docs/observability.md](docs/observability.md)
- Tests → [docs/testing.md](docs/testing.md)
- Fase 3 (consumo de `OrderPaid`: email de compra + entrega digital) → [docs/analysis-fase3-order-paid.md](docs/analysis-fase3-order-paid.md) + [docs/design-fase3-order-paid.md](docs/design-fase3-order-paid.md)
- Diseño futuro multi-pod (Redis pub/sub, ingesta Kafka) → [docs/sse-multipod-fanout.md](docs/sse-multipod-fanout.md) — **diseño, no estado actual**

## Reglas de oro del micro

- Cada canal (email/sms/web) es un adapter de salida independiente en `-channels`; el dominio
  decide el canal, el adapter solo entrega.
- El consumer de `OrderPaid` es una puerta de entrada al `SendNotificationUseCase` existente:
  idempotente por eventId (`processed_events`), DLQ propia, y resuelve el destinatario contra
  user-ms (cuenta de servicio interina) — el evento no lleva email (sin PII en el bus).
- SSE hoy es single-pod (fan-out en memoria). No asumas Redis pub/sub ni Kafka: están diseñados
  en `sse-multipod-fanout.md` pero **no implementados**.
