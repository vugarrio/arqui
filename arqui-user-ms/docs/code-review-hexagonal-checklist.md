# Checklist de code review — arquitectura hexagonal

## Objetivo
Usar esta checklist en revisiones de código para comprobar que los cambios respetan la convención arquitectónica vigente de `arqui-user-ms`.

> Referencia principal: `docs/hexagonal-ports-guideline.md`

## Regla base
Si hay duda:

- `application.port.in` = casos de uso
- `application.port.out` = dependencias externas necesarias para ejecutar casos de uso
- `domain` = negocio puro
- `domain.port.out` = excepción, no norma

---

## Checklist rápida de revisión

### 1. Ubicación del caso de uso
- [ ] El contrato del caso de uso está en `application.port.in`
- [ ] La implementación del caso de uso está en `application.<feature>.usecase`
- [ ] No hay `@Service`, `@Repository` ni anotaciones Spring en la implementación de `application.<feature>.usecase`

### 2. Ubicación de los puertos de salida
- [ ] Los puertos usados por el caso de uso están en `application.port.out`
- [ ] No se han creado nuevos puertos en `domain.port.out` salvo una justificación explícita de regla de dominio
- [ ] Si aparece un puerto nuevo, responde claramente a una necesidad del caso de uso o del dominio puro

### 3. Pureza del dominio
- [ ] `domain` no depende de Spring, JPA, JJWT, REST ni clases de infraestructura
- [ ] En `domain` solo hay modelo, value objects, excepciones, servicios o políticas puras
- [ ] No se han colado DTOs REST, entities JPA ni lógica técnica en `domain`

### 4. Orquestación en aplicación
- [ ] El caso de uso orquesta dependencias, pero no contiene detalles técnicos de framework
- [ ] La lógica de aplicación no usa clases de infraestructura concretas, solo interfaces
- [ ] No se mezclan responsabilidades de varios casos de uso en una sola clase

### 5. Implementaciones en infraestructura
- [ ] Las implementaciones reales de puertos viven en `infrastructure.adapter.out.*`
- [ ] Los adapters de entrada viven en `infrastructure.adapter.in.*`
- [ ] `SecurityConfig`, filtros JWT, JPA repositories y controllers siguen en infraestructura

### 6. Wiring y composición
- [ ] La composición de beans sigue en `infrastructure.config.BeanConfiguration` o configuración equivalente
- [ ] No se ha movido wiring técnico al dominio o a la capa de aplicación
- [ ] El módulo `bootstrap` sigue siendo fino: arranque, perfiles y properties

### 7. Dirección de dependencias
- [ ] `domain` no depende de `application`
- [ ] `application` no depende de `infrastructure`
- [ ] `infrastructure` implementa contratos del core, no al revés

### 8. Naming
- [ ] Los nombres reflejan intención de negocio o capacidad (`UseCase`, `Repository`, `TokenGenerator`, etc.)
- [ ] No aparecen nombres de framework o legacy como `Dao`, `Util`, `ServiceImpl`, `IUserService`
- [ ] Los nombres de paquetes siguen la convención del repo

### 9. Contratos API-first
- [ ] Si el cambio afecta a endpoints, primero se ha revisado o actualizado OpenAPI
- [ ] Los controllers implementan interfaces generadas, no contratos manuales paralelos
- [ ] La documentación y Postman están alineados con el contrato real

### 10. Validación final
- [ ] El cambio compila en Maven
- [ ] Los tests relevantes pasan
- [ ] No quedan imports viejos, paquetes huérfanos ni documentación contradictoria

---

## Checks críticos que deben bloquear la review
Si cualquiera de estos falla, el cambio no debería aprobarse sin corrección:

- `domain` depende de Spring/JPA/JWT/REST
- un caso de uso depende de una implementación concreta de infraestructura
- se crean puertos nuevos en una capa distinta de la acordada sin justificación
- se rompe el contrato OpenAPI o la implementación deja de ser API-first
- se mezclan reglas de negocio con configuración técnica o seguridad framework

---

## Ejemplos del repo para usar como referencia
- `application.port.in.auth.AuthenticateUserUseCase`
- `application.auth.usecase.AuthenticateUserUseCaseImpl`
- `application.port.out.persistence.UserRepository`
- `application.port.out.persistence.RoleRepository`
- `application.port.out.security.TokenGenerator`
- `infrastructure.adapter.out.persistence.UserPersistenceAdapter`
- `infrastructure.adapter.out.security.JwtTokenAdapter`
- `infrastructure.config.BeanConfiguration`

---

## Anti-patrones a vigilar
- mover lógica de negocio a controllers
- meter anotaciones Spring en `application.<feature>.usecase`
- crear repositorios o generators en paquetes arbitrarios
- dejar documentación con una convención distinta a la del código actual
- mezclar modelos de dominio con modelos REST o JPA

---

## Regla corta para reviewers
> Si el cambio necesita una abstracción para que un caso de uso funcione, esa abstracción debería vivir en `application.port.out.<category>`.
