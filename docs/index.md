# Router de documentación — Monorepo `arqui`

¿Qué buscas? → dónde está. No leas nada más de lo que la tarea pida.

| Busco… | Está en… |
|---|---|
| Arrancar todo en local | [README.md](../README.md) + `start-all.sh` |
| Cómo interactúan los 7 servicios (puertos, REST/gRPC, eventos) | [architecture.md](architecture.md) |
| Premisas del proyecto tienda (escala, requisitos reales, qué se aplaza) | [design-drivers.md](design-drivers.md) |
| Arquitectura objetivo de la tienda (product-ms, order-ms, notification-ms y billing-ms **implementados**, fases 1-6; solo la masterdata de catalog-ms sigue diseñada) | [architecture.md](architecture.md#ampliación-tienda--estado-real-por-fases-0-6-implementadas) |
| Análisis y diseño de product-ms (dominio, eventos, outbox, API) | [arqui-product-ms/docs/analysis.md](../arqui-product-ms/docs/analysis.md) + [design.md](../arqui-product-ms/docs/design.md) |
| Análisis y diseño de order-ms (carrito, checkout, pago, stock, frontera de `payment`) | [arqui-order-ms/docs/analysis.md](../arqui-order-ms/docs/analysis.md) + [design.md](../arqui-order-ms/docs/design.md) |
| Análisis y diseño de billing-ms (facturación — **implementado**, fase 4; pendiente E2E con frontends) | [arqui-billing-ms/docs/analysis.md](../arqui-billing-ms/docs/analysis.md) + [design.md](../arqui-billing-ms/docs/design.md) |
| Convenciones comunes (stacks, perfiles, logging, paquetes, plataforma) | [conventions.md](conventions.md) |
| **Cómo se aplica hexagonal dentro de un micro**: capas, puertos, adaptadores, naming, gRPC, traducción de errores — y qué micros la cumplen | [hexagonal-microservices-conventions.md](hexagonal-microservices-conventions.md) |
| Qué persistencia usa cada micro (JPA / Spring Data JDBC / SQL a mano) y cómo resuelve cada uno el optimistic locking | [architecture.md](architecture.md#persistencia) |
| **Deuda técnica**: qué sabemos que está mal, por qué importa y cómo se cierra | [technical-debt.md](technical-debt.md) |
| Política de migraciones de BD | [liquibase.md](liquibase.md) |
| Observabilidad: Grafana/Loki/Tempo/Prometheus, cómo instrumentar un micro, gotchas | [observability.md](observability.md) |
| Plataforma compartida: BOM + `arqui-security-starter`, cómo adopta un micro | [arqui-platform/README.md](../arqui-platform/README.md) |
| Por qué Outbox y no KafkaTemplate directo, JsonMapper vs deserializer automático | [messaging-patterns.md](messaging-patterns.md) |
| Push web en tiempo real (SSE multi-pod, fanout Redis, catch-up — **implementado**, fase 5) | [arqui-notification-ms/docs/sse-multipod-fanout.md](../arqui-notification-ms/docs/sse-multipod-fanout.md) + [plan](plans/2026-07-16-fase5-notificaciones-push-web.md) |
| Probar las APIs a mano | [postman/](postman/) |
| Planes de implementación (histórico) | [plans/](plans/) |
| Contexto interno de un micro | `arqui-<micro>/AGENTS.md` → su `docs/` |
| Cómo está organizado este propio sistema de contexto | [context-system.md](context-system.md) |
| Frontend React (web pública + CMS) | [arqui-web/AGENTS.md](../arqui-web/AGENTS.md) |
| Seguridad JWT en detalle | [arqui-user-ms/docs/security_design.md](../arqui-user-ms/docs/security_design.md) |
| Seguridad hoy vs futuro OAuth2 (Keycloak, Google federado) | [security-oauth2.md](security-oauth2.md) |
| Doc de producto del catálogo (AsciiDoc) | `arqui-catalog-ms/catalog-doc/` |
| Qué dicen las **fuentes externas** sobre Spring Boot 4 (modularización, Jackson 3, HTTP Service Clients, resiliencia, testing, checklist de migración) — referencia neutra, **no** las reglas de este repo | [references/spring-boot-4-best-practices.md](references/spring-boot-4-best-practices.md) |
| Otras guías técnicas de referencia (pattern matching Java 21, Kafka+Avro, plantilla multi-módulo, Spring Boot 3 → solo user-ms) | [references/](references/) |

## Regla de navegación

1. Nivel producto (este `docs/`): lo transversal — nada específico de un micro.
2. Nivel repo (`arqui-<micro>/docs/`): el detalle interno de cada pieza.
3. Un hecho vive en un solo sitio; si lo ves duplicado, es un bug de documentación.
