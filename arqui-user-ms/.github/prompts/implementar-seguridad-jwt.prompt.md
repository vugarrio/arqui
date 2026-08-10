# Implementar o revisar seguridad JWT en `arqui-user-ms`

Analiza y modifica el sistema de seguridad JWT respetando la arquitectura hexagonal y las decisiones activas del repo.

## Lee primero
- `docs/decisions.md`
- `docs/architecture.md`
- `docs/security_design.md`
- `docs/plans/2026-03-13-jwt-auth-roles.md`

## Revisa especialmente
- `arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/config/SecurityConfig.java`
- `arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/adapter/in/rest/security/JwtAuthenticationFilter.java`
- `arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/adapter/out/security/JwtTokenAdapter.java`
- `arqui-user-ms-bootstrap/src/main/resources/application.yml`

## Reglas obligatorias
- JWT usa claim `roles`.
- Los roles se manejan con prefijo `ROLE_`.
- `SecurityConfig`, filtros y adapters de seguridad viven en `infrastructure`.
- `bootstrap` conserva properties y arranque; no se convierte en capa de implementación.
- Si hay inconsistencia entre generación y consumo del token, corrígela en ambos lados.

## Qué espero en la respuesta
1. Diagnóstico del flujo actual.
2. Archivos a tocar y por qué.
3. Cambio mínimo necesario.
4. Validación ejecutada.
5. Riesgos o follow-ups opcionales.

