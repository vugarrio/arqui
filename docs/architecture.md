# Arquitectura cross-service — Monorepo `arqui`

Topología **real y verificada** a fecha 2026-07. Lo diseñado-pero-no-cableado se marca
explícitamente como tal: un agente no debe asumir infraestructura que no existe.

## Topología

```
        ┌─────────────────────────────┐      ┌──────────────────────┐
        │          arqui-web          │      │    arqui-web-vue     │
        │  web :5174    ·  cms :5175  │      │  (Vue, LEGADO :5173, │
        │        (React 19)           │      │    en retirada)      │
        └──────────────┬──────────────┘      └──────────┬───────────┘
                       │ REST + JWT                     │ REST + JWT
                       └───────────────┬────────────────┘
                                       ▼
                                ┌─────────────┐
                                │  user-ms    │ emite y valida JWT
                                │  REST :8081 │
                                └─────────────┘
 ┌─────────────┐              ┌──────────────────┐
 │ catalog-ms  │              │ notification-ms  │
 │ REST :8083  │              │ REST + SSE :8082 │──► SMTP mailpit :1025 (local)
 │ gRPC :9090  │──► Redis     │                  │
 └─────────────┘   (caché)    └──────────────────┘
```

BDs (database-per-service lógico, 3 BDs en un Postgres local):
`user-ms → userdb` · `catalog-ms → catalogdb` · `notification-ms → notificationdb`.

## Comunicación síncrona (REST / gRPC)

| Llamante | Llamado | Protocolo | Para qué |
|---|---|---|---|
| arqui-web (web y cms) | user-ms :8081 | REST + JWT | login, gestión de usuarios (`VITE_API_BASE_URL`) |
| — | catalog-ms :8083 / :9090 | REST / gRPC | **expuesto sin consumidor interno hoy**; clientes externos o futuros |
| — | notification-ms :8082 | REST / SSE | **expuesto sin llamante cableado hoy** |

gRPC solo lo expone catalog-ms (:9090). Ningún módulo del monorepo lo consume todavía.

## Comunicación asíncrona (eventos) — DISEÑADA, NO IMPLEMENTADA

- Los eventos de dominio existen **in-process** (p. ej. `NotificationSentEvent`; ver el paquete
  `domain/event` del dominio de notification-ms).
- **No hay broker activo**: Kafka está comentado en [docker/docker-compose.yml](../docker/docker-compose.yml)
  y ningún micro tiene producer/consumer.
- Si una tarea pide "publicar a Kafka", implica primero levantar el broker y añadir la
  infraestructura de mensajería: no existe nada a lo que enchufarse.

## Persistencia

- **Database-per-service, sagrado**: `userdb`, `catalogdb`, `notificationdb`. En local son 3 BDs
  lógicas en un único Postgres ([docker/postgres/init](../docker/postgres/init)); en despliegue
  real serían instancias separadas. Ningún micro toca la BD de otro.
- Migraciones de BD → convención común en [conventions.md](conventions.md).
- catalog-ms usa Redis como caché (contenedor `redis` en compose).

## Autenticación (estado real)

- user-ms **emite y valida** JWT (roles en claim `roles`, detalle en
  [arqui-user-ms/docs/security_design.md](../arqui-user-ms/docs/security_design.md)).
- catalog-ms y notification-ms **no validan JWT hoy** (sin resource server configurado).
  Es un gap conocido, no una decisión: no documentes sus endpoints como protegidos.
