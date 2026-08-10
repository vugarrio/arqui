# Arquitectura interna — arqui-user-ms

Reglas por capa. El naming hexagonal común está en
[../../docs/conventions.md](../../docs/conventions.md); aquí solo lo específico de este micro.

## Contrato por módulo

### `domain`
- Solo Java puro. Sin Spring, JPA, JJWT, anotaciones web ni clases de seguridad.
- Viven aquí: entidades (`User`, `Role`), value objects, excepciones de dominio y puertos de dominio.

### `application`
- Orquesta casos de uso; define puertos de entrada y salida de aplicación.
- Sin `@Service`, `@Repository`, `@Component` ni dependencias HTTP.
- La composición se resuelve fuera de esta capa.

### `infrastructure` (3 submódulos)
- `-jpa`: entidades JPA, repositorios Spring Data, changelogs Liquibase.
- `-rest`: contrato `openapi/user-api.yaml`, interfaces generadas, controllers que las implementan, mappers.
- `-security`: `SecurityConfig`, `JwtAuthenticationFilter`, `JwtTokenAdapter`, password encoders,
  entry points y handlers. **La seguridad vive aquí, no en bootstrap** (decisión activa nº 5).
- El porqué de la partición en submódulos: [infrastructure-multimodule-analysis.md](infrastructure-multimodule-analysis.md).

### `bootstrap`
- Fino: `@SpringBootApplication`, perfiles, properties y arranque.
- Composition root mínima; no absorbe implementación técnica.
- Hospeda los tests de integración (p. ej. `AuthLoginIntegrationTest`).

## API-first

- El contrato OpenAPI va primero; los controllers implementan interfaces generadas (`UsersApi`, etc.).
- No se crean endpoints manuales que dupliquen contratos generados ni se edita lo generado.

## JWT y autorización (resumen operativo)

- Roles en claim `roles`; authorities internas con prefijo `ROLE_`.
- Si llega un rol sin prefijo en un punto de integración, se normaliza antes de autorizar.
- Detalle completo: [security_design.md](security_design.md).

## Validación antes de cerrar una tarea

1. Compila el módulo afectado o el proyecto completo (`mvn install` desde el parent).
2. Ejecuta los tests relacionados (ver [testing.md](testing.md)).
3. Verifica que el cambio no rompe OpenAPI, wiring ni la separación entre módulos.
