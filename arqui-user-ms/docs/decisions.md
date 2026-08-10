# Decisiones activas — arqui-user-ms

Última actualización: 2026-07-03 (migrado desde `.github/context/active-decisions.md`, 2026-03-20).

Este fichero captura contexto **no inferible del código**: decisiones ya tomadas que un agente
debe respetar. Si una propuesta las contradice, primero se justifica el cambio y se actualiza aquí.

## 1. JWT con roles en claim `roles` — aprobado
- El token JWT publica los roles en el claim `roles`.
- Impacto: filtros, adapters JWT y tests leen/escriben ese claim.

## 2. Authorities con prefijo `ROLE_` — aprobado
- Los roles del sistema se manejan con prefijo `ROLE_` (`ROLE_USER`, `ROLE_ADMIN`).
- Impacto: generación del token, persistencia de roles, `JwtAuthenticationFilter`,
  `SecurityConfig` y tests deben ser consistentes.

## 3. Controllers implementan interfaces OpenAPI — aprobado
- No crear endpoints manuales que dupliquen contratos ya generados.

## 4. Virtual Threads activados — aprobado
- Se mantiene `spring.threads.virtual.enabled=true`.
- Preferir modelo imperativo simple; no introducir reactividad sin necesidad demostrada.

## 5. La seguridad técnica vive en `infrastructure` — fijado
- Concretamente en el submódulo `arqui-user-ms-infrastructure-security`: `SecurityConfig`,
  filtros, adapters JWT, password encoders, entry points y handlers.
- `bootstrap` solo arranque, propiedades, perfiles y composición mínima.
- Motivo: Spring Security y JWT son detalle técnico de infraestructura en hexagonal.

## 6. Stack congelado en Java 21 / Boot 3.5 — deliberado
- Este micro es la línea "conservadora/LTS" del monorepo; no lo subas a Boot 4 / Java 25
  como efecto lateral de otra tarea (contexto en [../../docs/conventions.md](../../docs/conventions.md)).
