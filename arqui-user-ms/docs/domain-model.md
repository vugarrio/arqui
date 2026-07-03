# Modelo de dominio — arqui-user-ms

Este doc **apunta** al código; los campos exactos se leen en las clases (Regla B del monorepo).
Raíz: [`arqui-user-ms-domain/src/main/java/com/empresa/user`](../arqui-user-ms-domain/src/main/java/com/empresa/user).

## Agregados y entidades

- `User` — agregado raíz: identidad, credenciales, estado y roles.
- `Role` — rol de sistema (con `RoleId`); se persiste y viaja en el JWT como `ROLE_*`.

## Value Objects (records con validación en compact constructor)

- `UserId`, `RoleId` — identidades tipadas (nada de `Long` desnudos cruzando capas).
- `Email` — formato validado al construir (`InvalidEmailException`).
- `Address` — dirección postal.
- `UserStatus` — estado del usuario (activación/suspensión).

## Excepciones de dominio

Jerarquía bajo `DomainException`: `UserNotFoundException`, `InvalidCredentialsException`,
`InvalidRefreshTokenException`, `EmailAlreadyExistsException`, `InvalidEmailException`.
Los adapters REST las traducen a códigos HTTP; el dominio no conoce HTTP.

## Reglas del modelo

- Java puro: sin anotaciones de Spring/JPA/Jackson en este módulo.
- La validación estructural vive en el constructor del VO, no en el controller.
- Los puertos que el dominio necesita (p. ej. repositorio de usuarios) se definen aquí y se
  implementan en `infrastructure` (guía: [hexagonal-ports-guideline.md](hexagonal-ports-guideline.md)).
