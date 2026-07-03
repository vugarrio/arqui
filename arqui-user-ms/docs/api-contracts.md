# Contratos de API — arqui-user-ms

Este doc **apunta** al contrato; no lo copia (Regla B del monorepo). La fuente de verdad es el YAML.

## Contrato REST (OpenAPI)

- Fuente: [`arqui-user-ms-infrastructure-rest/src/main/resources/openapi/user-api.yaml`](../arqui-user-ms-infrastructure/arqui-user-ms-infrastructure-rest/src/main/resources/openapi/user-api.yaml)
- Generación: OpenAPI Generator (plugin Maven en el pom de `arqui-user-ms-infrastructure-rest`)
  produce interfaces (`UsersApi`, `AuthApi`, …) y DTOs bajo `target/generated-sources`.
- Los controllers **implementan** esas interfaces; lo generado no se edita ni se commitea.

## Superficie actual (solo índice; el detalle está en el YAML)

- `/auth/login`, `/auth/register`, `/auth/refresh` — públicos
- `/users/me`, `/users`, `/users/{id}`, `/users/{id}/status`, `/users/{id}/roles` — JWT
- `/roles` — JWT

## Autenticación del contrato

- Bearer JWT; roles en claim `roles` (decisión activa nº 1 en [decisions.md](decisions.md)).
- Diseño completo: [security_design.md](security_design.md).

## Al cambiar el contrato

1. Editar el YAML primero (API-first), regenerar y compilar.
2. Revisar consumidores listados en [dependencies.md](dependencies.md).
3. Actualizar la colección Postman del workspace ([../../docs/postman/](../../docs/postman/)).
