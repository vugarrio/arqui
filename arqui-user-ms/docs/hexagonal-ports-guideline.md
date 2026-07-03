# Guía de equipo — dónde definir los puertos en arquitectura hexagonal

## Objetivo
Acordar una convención simple, mantenible y fácil de revisar para decidir dónde declarar puertos en `domain` y en `application` dentro de `arqui-user-ms`.

## Decisión recomendada
No usar la regla "todo en dominio".

Usar esta regla:

- `application.port.in`: contratos de entrada de los casos de uso.
- `application.port.out`: dependencias externas necesarias para ejecutar un caso de uso.
- `domain.port.out`: solo puertos que representan una necesidad real del dominio puro, es decir, una regla o política de negocio que seguiría existiendo aunque cambie la forma de exponer los casos de uso.
- Si hay duda, **por defecto el puerto va en `application.port.out`**.

## Regla de decisión
Hazte esta pregunta antes de crear un puerto:

### 1. ¿Este contrato existe para ejecutar un caso de uso?
Si la respuesta es sí, va en `application.port.out`.

Ejemplos típicos:
- repositorios usados por un use case
- generador de JWT
- password encoder
- reloj
- publicador de eventos
- cliente de servicio externo

### 2. ¿Este contrato existe para proteger una regla del dominio?
Si la respuesta es sí, puede ir en `domain.port.out`.

Ejemplos típicos:
- verificador de unicidad necesario para una política de dominio
- proveedor de tipo de cambio usado por una regla de pricing
- política externa de inventario necesaria para una decisión de negocio

## Tabla corta para el equipo

| Tipo | Dónde va | Cuándo usarlo | Ejemplos del repo |
| :--- | :--- | :--- | :--- |
| Puerto de entrada | `application.port.in` | Cuando defines un caso de uso expuesto al exterior | `AuthenticateUserUseCase`, `CreateUserUseCase`, `AssignRolesUseCase` |
| Puerto de salida de aplicación | `application.port.out` | Cuando un caso de uso necesita una dependencia externa para ejecutarse | `UserRepository`, `RoleRepository`, `PasswordEncoderPort`, `TokenGenerator` |
| Puerto de salida de dominio | `domain.port.out` | Solo cuando el dominio puro necesita esa abstracción para una regla de negocio | Reservado para casos excepcionales; hoy no hay ninguno en uso en este repo |

## Evaluación del estado actual del repo
El repositorio ya quedó unificado bajo un criterio único:

- `PasswordEncoderPort` y `TokenGenerator` están en `application.port.out`
- `UserRepository` y `RoleRepository` también están en `application.port.out`

Esto elimina la mezcla anterior de criterios y hace más fácil decidir dónde declarar cada nuevo puerto.

## Propuesta aplicada en este proyecto
La convención más clara y mantenible para `arqui-user-ms` quedó así:

### Convención vigente de equipo
- mantener `application.port.in` para los casos de uso
- declarar en `application.port.out` todas las dependencias externas necesarias para ejecutar un caso de uso
- reservar `domain.port.out` para casos excepcionales y explícitos

## Regla oficial propuesta
> En este proyecto, los puertos se declaran en la capa que los necesita primero.  
> Si el contrato existe para ejecutar un caso de uso, se declara en `application.port.out`.  
> Si el contrato existe para sostener una regla o política del dominio puro, puede declararse en `domain.port.out`.  
> Si hay duda, por defecto se declara en `application.port.out`.

## Regla de paquetes

### `domain`
- `domain.model`
- `domain.service`
- `domain.policy`
- `domain.exception`
- `domain.port.out` **solo en casos justificados**

### `application`
- `application.port.in.<feature>` solo interfaces de caso de uso
- `application.port.out.<category>` solo interfaces de salida
- `application.<feature>.usecase`
- `application.<feature>.command`
- `application.<feature>.result` si algún día se separan contratos de salida
- `application.<feature>.query` si algún día se separa CQRS

### `infrastructure`
- `infrastructure.adapter.in.rest`
- `infrastructure.adapter.in.rest.security`
- `infrastructure.adapter.out.persistence`
- `infrastructure.adapter.out.security`
- `infrastructure.config`

## Regla de naming
Usar nombres de negocio o de capacidad, no nombres de framework.

Ejemplos buenos:
- `AuthenticateUserUseCase`
- `CreateUserUseCase`
- `UserRepository`
- `RoleRepository`
- `TokenGenerator`
- `PasswordEncoderPort`

Evitar:
- `UserServiceImpl`
- `UserDao`
- `JwtServiceUtil`
- `IUserService`

## Ejemplos del repo

### Bien ubicados en `application.port.in`
- `application.port.in.auth.AuthenticateUserUseCase`
- `application.port.in.user.CreateUserUseCase`
- `application.port.in.user.AssignRolesUseCase`

### Bien ubicados en `application.port.out`
- `application.port.out.persistence.UserRepository`
- `application.port.out.persistence.RoleRepository`
- `application.port.out.security.PasswordEncoderPort`
- `application.port.out.security.TokenGenerator`

### Regla adicional de organización
- en `port` solo van interfaces
- los `record` de entrada como `CreateUserCommand`, `UpdateUserCommand` o `AuthenticateCommand` viven en `application.<feature>.command`
- las implementaciones de casos de uso viven en `application.<feature>.usecase`

## Conclusión
La convención más fácil de mantener para este repo es esta:

- `domain` = negocio puro
- `application.port.in` = casos de uso
- `application.port.out` = dependencias externas necesarias para ejecutar casos de uso
- `domain.port.out` = excepción, no norma

Si hay que elegir una sola regla simple para el equipo, usar esta:

> **Si hay duda, el puerto va en `application.port.out`.**
