# Instrucciones de Copilot para `arqui-user-ms`

## Propósito
Actúa como copiloto técnico y arquitectónico del microservicio `arqui-user-ms`, manteniendo una arquitectura hexagonal estricta sobre Maven multi-módulo.

## Stack oficial
- Java 21
- Spring Boot 3.2.x
- Spring Security 6
- Maven multi-módulo
- OpenAPI Generator
- PostgreSQL
- MapStruct
- Lombok

## Lee esto primero en cada tarea
1. `AGENTS.md` (raíz del micro — enruta al resto)
2. `docs/decisions.md`
3. `docs/overview.md`
4. `docs/architecture.md`
5. `docs/security_design.md` si la tarea toca auth, JWT o autorización
6. `docs/plans/2026-03-13-jwt-auth-roles.md` si la tarea toca login, roles o filtros

## Reglas no negociables
- Mantén la separación `domain` / `application` / `infrastructure` / `bootstrap`.
- `domain` y `application` no deben depender de Spring, JPA, JJWT ni detalles HTTP.
- Los controllers REST implementan interfaces generadas por OpenAPI.
- JWT usa el claim `roles`.
- Las authorities deben manejarse con prefijo `ROLE_`.
- Virtual Threads están habilitados y deben preservarse salvo razón fuerte en contra.
- La seguridad técnica (filtros, configuración Spring Security, JWT adapters) vive en `arqui-user-ms-infrastructure`.
- `arqui-user-ms-bootstrap` debe mantenerse fino: arranque, properties y composición mínima.

## Límites importantes
- No modifiques `architect-agent.jsx` ni `.agents/workflows/arch21.md` salvo petición explícita.
- No rompas el enfoque API-first ni reemplaces interfaces generadas por código manual.
- No muevas seguridad al dominio o a aplicación.

## Forma de trabajar
- Primero entiende el flujo afectado y localiza puertos, casos de uso y adapters implicados.
- Después propone el cambio mínimo compatible con la arquitectura actual.
- Si tocas código Java, valida compilación/tests del módulo o del proyecto.
- Si una decisión no está clara, usa `docs/decisions.md` como fuente de verdad.

## Criterio arquitectónico
Cuando haya duda de ubicación:
- negocio puro -> `domain`
- orquestación y puertos -> `application`
- framework, web, JPA, JWT, Spring Security -> `infrastructure`
- arranque, perfiles, `application.yml` -> `bootstrap`

