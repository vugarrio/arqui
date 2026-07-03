# AGENTS.md — arqui-notification-ms

Microservicio de notificaciones multicanal: email, SMS y web en tiempo real (SSE).
**Stack:** Java 25 · Spring Boot 4.0.x · Maven multi-módulo · paquetes `com.empresa.notification`.
Convenciones comunes del monorepo: [../docs/conventions.md](../docs/conventions.md) (no se repiten aquí).

## Módulos

| Módulo | Qué contiene |
|---|---|
| `arqui-notification-ms-domain` | Java puro: `Notification`, VOs, estados, eventos de dominio |
| `arqui-notification-ms-application` | casos de uso de envío/lectura |
| `arqui-notification-ms-infrastructure` | 3 submódulos: `-rest` (OpenAPI + SSE), `-channels` (email/sms/web), `-persistence` (JPA) |
| `arqui-notification-ms-boot` | arranque, `application*.yml` (:8082, SMTP local mailpit :1025) |

## Contexto por tarea

- Qué es y cómo se organiza → [docs/overview.md](docs/overview.md)
- Reglas por capa y flujo SSE actual → [docs/architecture.md](docs/architecture.md)
- Decisiones activas → [docs/decisions.md](docs/decisions.md)
- Qué expone / qué consume → [docs/dependencies.md](docs/dependencies.md)
- Contrato REST + canal SSE → [docs/api-contracts.md](docs/api-contracts.md)
- SSE, métricas y límites actuales → [docs/observability.md](docs/observability.md)
- Tests → [docs/testing.md](docs/testing.md)
- Diseño futuro multi-pod (Redis pub/sub, ingesta Kafka) → [docs/sse-multipod-fanout.md](docs/sse-multipod-fanout.md) — **diseño, no estado actual**

## Reglas de oro del micro

- Cada canal (email/sms/web) es un adapter de salida independiente en `-channels`; el dominio
  decide el canal, el adapter solo entrega.
- SSE hoy es single-pod (fan-out en memoria). No asumas Redis pub/sub ni Kafka: están diseñados
  en `sse-multipod-fanout.md` pero **no implementados**.
