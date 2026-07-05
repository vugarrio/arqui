# Router de documentación — Monorepo `arqui`

¿Qué buscas? → dónde está. No leas nada más de lo que la tarea pida.

| Busco… | Está en… |
|---|---|
| Arrancar todo en local | [README.md](../README.md) + `start-all.sh` |
| Cómo interactúan los 4 proyectos (puertos, REST/gRPC, eventos) | [architecture.md](architecture.md) |
| Premisas del proyecto tienda (escala, requisitos reales, qué se aplaza) | [design-drivers.md](design-drivers.md) |
| Arquitectura objetivo de la tienda (product-ms, order-ms — diseñada, no implementada) | [architecture.md](architecture.md#ampliación-tienda--arquitectura-objetivo-diseñada-no-implementada) |
| Convenciones comunes (stacks, naming hexagonal, paquetes, BD) | [conventions.md](conventions.md) |
| Política de migraciones de BD | [liquibase.md](liquibase.md) |
| Probar las APIs a mano | [postman/](postman/) |
| Planes de implementación (histórico) | [plans/](plans/) |
| Contexto interno de un micro | `arqui-<micro>/AGENTS.md` → su `docs/` |
| Cómo está organizado este propio sistema de contexto | [context-system.md](context-system.md) |
| Frontend React (web pública + CMS) | [arqui-web/AGENTS.md](../arqui-web/AGENTS.md) |
| Seguridad JWT en detalle | [arqui-user-ms/docs/security_design.md](../arqui-user-ms/docs/security_design.md) |
| Seguridad hoy vs futuro OAuth2 (Keycloak, Google federado) | [security-oauth2.md](security-oauth2.md) |
| Doc de producto del catálogo (AsciiDoc) | `arqui-catalog-ms/catalog-doc/` |

## Regla de navegación

1. Nivel producto (este `docs/`): lo transversal — nada específico de un micro.
2. Nivel repo (`arqui-<micro>/docs/`): el detalle interno de cada pieza.
3. Un hecho vive en un solo sitio; si lo ves duplicado, es un bug de documentación.
