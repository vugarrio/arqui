# AGENTS.md — Monorepo `arqui`

Monorepo de referencia: **6 microservicios + gateway** (hexagonal multi-módulo), una plataforma
compartida de starters y 1 frontend React. Estado: **fases 0-6 implementadas y mergeadas**.
Punto de entrada para agentes. Para el detalle de cada pieza, sigue los enlaces.

## Mapa de proyectos

| Proyecto | Qué es | Stack | Contexto de agente |
|---|---|---|---|
| arqui-gateway | Punto único de entrada `/api/**` (REST :8080) — SCG reactivo | Java 25 · Boot 4.1 | [AGENTS.md](arqui-gateway/AGENTS.md) |
| arqui-catalog-ms | Datos de referencia (REST :8083 + gRPC :9090) | Java 25 · Boot 4 | [AGENTS.md](arqui-catalog-ms/AGENTS.md) |
| arqui-user-ms | Usuarios, JWT, roles (REST :8081) | Java 21 · Boot 3.5 | [AGENTS.md](arqui-user-ms/AGENTS.md) |
| arqui-notification-ms | Email/SMS + push web SSE en tiempo real (REST :8082) | Java 25 · Boot 4 | [AGENTS.md](arqui-notification-ms/AGENTS.md) |
| arqui-product-ms | Ficha de producto y precio, fuente de verdad de la tienda (REST :8085) | Java 25 · Boot 4.1 | [AGENTS.md](arqui-product-ms/AGENTS.md) |
| arqui-order-ms | Carrito, checkout, pedidos, stock/reservas, cupones, backoffice admin, pago con banco mock (REST :8084) | Java 25 · Boot 4.1 | [AGENTS.md](arqui-order-ms/AGENTS.md) |
| arqui-billing-ms | Facturación: factura simplificada inmutable desde `OrderPaid`, PDF bajo demanda (REST :8086) | Java 25 · Boot 4.1 | [AGENTS.md](arqui-billing-ms/AGENTS.md) |
| arqui-web | Frontend: web pública (:5174) + CMS (:5175) | React 19 · Vite | [AGENTS.md](arqui-web/AGENTS.md) |
| arqui-platform | Plataforma compartida (librería, no se despliega): BOM + `arqui-security-starter` (JWT + `CurrentUser`, fase 6) | Java 25 · Boot 4.1 | [README.md](arqui-platform/README.md) |

> `arqui-web-vue/` es el frontend Vue **legado** (:5173), en retirada tras la migración a React.
> No añadas funcionalidad ahí; su contexto es [arqui-web/MIGRATION.md](arqui-web/MIGRATION.md).

## Contexto transversal

- [docs/index.md](docs/index.md) — router de documentación
- [docs/architecture.md](docs/architecture.md) — cómo interactúan los 7 servicios (topología real, estado por fases)
- [docs/conventions.md](docs/conventions.md) — reglas que aplican a TODOS
- [docs/observability.md](docs/observability.md) — las 3 señales a Grafana/Loki/Tempo/Prometheus

## Reglas de oro

- Database-per-service (lógico en local: `userdb`, `catalogdb`, `notificationdb`, `productdb`, `orderdb`, `billingdb` en un Postgres).
- La seguridad de los micros Boot 4 (resource server JWT + identidad `CurrentUser` desde el `sub`) vive en `arqui-security-starter`; se instala (`mvn install`) ANTES que los micros. La observabilidad NO es un starter (patrón por-micro en `docs/observability.md`).
- API-first: el contrato va primero; los controllers implementan interfaces generadas.
- Un hecho, una fuente: lo común vive en `docs/conventions.md`; los micros enlazan, no copian.
- Los docs apuntan al código (enlaces a `.yaml`/`.proto`/clases), nunca lo copian.
