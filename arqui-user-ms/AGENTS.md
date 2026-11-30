# AGENTS.md — arqui-user-ms

Microservicio de usuarios: autenticación JWT y autorización por roles.
**Stack:** Java 21 · Spring Boot 3.5.x · Maven multi-módulo · paquetes `es.ugarrio.arqui.user`.
Convenciones comunes del monorepo: [../docs/conventions.md](../docs/conventions.md) (no se repiten aquí).

## Módulos

| Módulo | Qué contiene |
|---|---|
| `arqui-user-ms-domain` | Java puro: `User`, `Role`, VOs, excepciones, puertos |
| `arqui-user-ms-application` | casos de uso y puertos in/out de aplicación |
| `arqui-user-ms-infrastructure` | 3 submódulos: `-jpa`, `-rest` (OpenAPI), `-security` (JWT) |
| `arqui-user-ms-bootstrap` | `@SpringBootApplication`, perfiles, `application*.yml`, tests de integración |

## Contexto por tarea

- Qué es y cómo se organiza → [docs/overview.md](docs/overview.md)
- Reglas por capa (qué puede vivir dónde) → [docs/architecture.md](docs/architecture.md)
- Decisiones activas (JWT, `ROLE_`, seguridad en infra) → [docs/decisions.md](docs/decisions.md) ← **leer antes de tocar seguridad**
- Qué expone / quién lo consume → [docs/dependencies.md](docs/dependencies.md)
- Contrato REST → [docs/api-contracts.md](docs/api-contracts.md)
- Modelo de dominio → [docs/domain-model.md](docs/domain-model.md)
- Tests y comandos → [docs/testing.md](docs/testing.md)
- Diseño de seguridad en detalle → [docs/security_design.md](docs/security_design.md)

## Reglas de oro del micro

- El dominio no conoce Spring. El compilador lo impone: no añadas dependencias a los poms para saltártelo.
- Controllers implementan interfaces generadas desde el contrato OpenAPI; lo generado no se edita.
- Si una propuesta contradice [docs/decisions.md](docs/decisions.md), primero se cambia la decisión ahí.
