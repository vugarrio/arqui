# Overview — arqui-user-ms

## Qué es

Microservicio corporativo de usuarios con arquitectura hexagonal estricta y Maven multi-módulo.
Gestiona usuarios, autenticación JWT y autorización basada en roles, manteniendo el negocio
aislado de Spring y de detalles de infraestructura.

Es el micro "conservador" del monorepo (Java 21 / Boot 3.5) y el único que emite y valida JWT:
el resto de piezas delegan la identidad en él (ver [dependencies.md](dependencies.md)).

## Módulos

- `arqui-user-ms-domain` — modelo de dominio, value objects, excepciones y puertos puros.
- `arqui-user-ms-application` — casos de uso, comandos y puertos de entrada/salida.
- `arqui-user-ms-infrastructure` — agregador con 3 adapters como submódulos:
  - `arqui-user-ms-infrastructure-jpa` — persistencia (Postgres `userdb`, Liquibase)
  - `arqui-user-ms-infrastructure-rest` — controllers + contrato OpenAPI y código generado
  - `arqui-user-ms-infrastructure-security` — `SecurityConfig`, `JwtAuthenticationFilter`, `JwtTokenAdapter`
- `arqui-user-ms-bootstrap` — `@SpringBootApplication`, perfiles, `application*.yml` (puerto :8081,
  Virtual Threads) y tests de integración.

## Ficheros guía

- [security_design.md](security_design.md) — diseño completo de seguridad
- [../arqui-user-ms-infrastructure/arqui-user-ms-infrastructure-rest/src/main/resources/openapi/user-api.yaml](../arqui-user-ms-infrastructure/arqui-user-ms-infrastructure-rest/src/main/resources/openapi/user-api.yaml) — contrato
- `pom.xml` (parent) — versiones y módulos

## Docs internos complementarios (preexistentes)

- [hexagonal-ports-guideline.md](hexagonal-ports-guideline.md) — guía de puertos
- [code-review-hexagonal-checklist.md](code-review-hexagonal-checklist.md) — checklist de revisión
- [infrastructure-multimodule-analysis.md](infrastructure-multimodule-analysis.md) — por qué infra se partió en submódulos
- [rendimiento-webflux-vs-virtual-threads.md](rendimiento-webflux-vs-virtual-threads.md) — análisis Loom vs reactivo
