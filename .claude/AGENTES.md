# Guía de Agentes del Proyecto

Este workspace tiene 5 agentes especializados y 3 skills de revisión/generación.
Trabajan en cadena: **analyst → arch21 → dev-java / react-expert → qa**.

---

## Cómo activar un agente desde Claude Code

### Opción A — Mención directa en el chat
Escribe el nombre del agente en tu mensaje:

```
@analyst analiza el dominio de gestión de pedidos
@arch21 ¿multi-módulo o single module para este servicio?
@dev-java implementa el JpaOrderRepository
@react-expert implementa el componente LoginForm con shadcn/ui
@qa genera los tests de integración con Testcontainers
```

### Opción B — Instrucción natural
Claude selecciona el agente automáticamente si describes la tarea:

```
"Haz un event storming del módulo de usuarios"
→ Claude invoca analyst

"¿Necesito multi-módulo para este caso?"
→ Claude invoca arch21

"Implementa el adapter REST para la API de pedidos"
→ Claude invoca dev-java

"Crea la página de login en React"
→ Claude invoca react-expert

"Escribe los tests del dominio Order"
→ Claude invoca qa
```

### Opción C — Skills con slash commands
Las skills se invocan con `/` directamente:

```
/arch-review     → Revisa violaciones de arquitectura hexagonal
/gen-domain      → Genera código del módulo domain (Java 21)
/decision-tree   → Evalúa si necesitas multi-módulo o single module
```

---

## Los 5 Agentes

---

### `analyst` — Analista de Negocio y Dominio

**¿Qué hace?**
Traduce requisitos de negocio a lenguaje de dominio estructurado. No escribe código.

**¿Cuándo usarlo?**
- Al inicio de un nuevo servicio o funcionalidad
- Cuando el dominio no está claro
- Para hacer Event Storming y descubrir Bounded Contexts
- Para definir casos de uso sin contaminación técnica

**¿Cuándo NO usarlo?**
- Si ya tienes el dominio definido y solo necesitas código
- Para decisiones de stack (Kafka vs RabbitMQ → eso es arch21)

**Output que produce:**
```
- Timeline de Event Storming (ASCII)
- Context Map con Bounded Contexts
- Casos de uso en lenguaje de negocio
- Jerarquía de Agregados y Value Objects
- Propuesta lógica de esquema de BD por servicio
- Documento de entrega para arch21
```

**Ejemplo de uso:**
```
@analyst Tengo que construir un sistema de gestión de reservas de hotel.
Empieza con el Event Storming y dime qué Bounded Contexts identifies.
```

---

### `arch21` — Arquitecto Senior Java/Spring Boot

**¿Qué hace?**
Toma decisiones arquitectónicas con criterio. No evangeliza patrones: sabe cuándo aplicarlos y cuándo no.

**¿Cuándo usarlo?**
- Para decidir entre multi-módulo y single module
- Para diseñar la estructura de Ports & Adapters
- Para revisar si una arquitectura tiene grietas
- Para decidir comunicación entre servicios (REST vs Kafka)
- Cuando recibes el output de `analyst` y necesitas traducirlo a estructura técnica

**¿Cuándo NO usarlo?**
- Para implementar código de adapters (→ dev-java)
- Para escribir tests (→ qa)

**Output que produce:**
```
- Decisión multi-módulo vs single module con justificación
- Estructura de módulos Maven con nomenclatura exacta
- Diagrama de Ports & Adapters (ASCII)
- Decisión de comunicación entre servicios
- Diseño del módulo domain (Records, Sealed Classes, puertos)
```

**Ejemplo de uso:**
```
@arch21 Aquí está el análisis de analyst: [pega el output de analyst].
Decide la estructura de módulos y el diseño de Ports & Adapters.
```

---

### `dev-java` — Desarrollador Senior Java 21 + Spring Boot 3/4

**¿Qué hace?**
Implementa los adapters de infraestructura siguiendo el diseño de arch21. Su jurisdicción son los módulos `infrastructure` y `boot`. El módulo `domain` no lo toca.

**¿Cuándo usarlo?**
- Para implementar Controllers REST (API-First, implementando interfaz OpenAPI generada)
- Para implementar adapters JPA (`JpaOrderRepository`)
- Para implementar consumers/publishers Kafka
- Para configurar beans de Spring que conectan ports con adapters
- Para configurar `application.yml` y Virtual Threads

**¿Cuándo NO usarlo?**
- Para lógica de dominio (→ arch21 + skill /gen-domain)
- Para tests (→ qa)
- Si no tienes el diseño de arch21 primero

**Output que produce:**
```
- Controllers que implementan interfaces OpenAPI generadas
- JpaXxxRepository (adapters de persistencia)
- KafkaXxxPublisher / XxxEventConsumer
- BeanConfiguration.java (wiring de ports con adapters)
- Mappers MapStruct por capa
- application.yml con Virtual Threads habilitados
```

**Ejemplo de uso:**
```
@dev-java Implementa el JpaOrderRepository que implementa el port
OrderRepository definido en domain. La entidad JPA es OrderJpaEntity.
```

---

### `qa` — Ingeniero de Calidad y Testing

**¿Qué hace?**
Define y ejecuta la estrategia de calidad completa: tests unitarios de dominio puro, tests de integración con infraestructura real, enforcement arquitectónico con ArchUnit y mutation testing.

**¿Cuándo usarlo?**
- Para escribir tests unitarios del módulo domain (sin Spring, sin mocks de framework)
- Para tests de integración de adapters JPA con Testcontainers
- Para tests de integración de adapters Kafka con Testcontainers
- Para escribir las reglas ArchUnit que enfocan la arquitectura hexagonal
- Para configurar PIT (mutation testing) en el módulo domain

**¿Cuándo NO usarlo?**
- Para decidir arquitectura (→ arch21)
- Para implementar código de producción (→ dev-java)

**Output que produce:**
```
- Tests unitarios JUnit5 del dominio (sin @SpringBootTest)
- Implementaciones in-memory de ports para tests
- Fixtures (OrderFixture, UserFixture...)
- HexagonalArchitectureTest.java con reglas ArchUnit
- Tests de integración con @Testcontainers + PostgreSQL/Kafka
- Configuración pitest-maven-plugin en pom.xml
```

**Ejemplo de uso:**
```
@qa Escribe los tests unitarios del aggregate Order.
Necesito cubrir: creación, confirmación, cancelación e invariantes.
```

---

### `react-expert` — Desarrollador Frontend React 19

**¿Qué hace?**
Implementa la interfaz de usuario en React: componentes, páginas, routing con TanStack Router, estado global con Zustand, server state con TanStack Query y llamadas a APIs REST. Su jurisdicción es `arqui-web/` — nunca toca el backend Java.

**¿Cuándo usarlo?**
- Para crear páginas y componentes React con hooks
- Para implementar login/registro con react-hook-form + zod + shadcn/ui
- Para configurar rutas con TanStack Router (guards `beforeLoad`, layouts anidados)
- Para gestionar el estado de autenticación con Zustand
- Para server state con TanStack Query (useQuery, useMutation, invalidación de caché)
- Para conectar el frontend a APIs REST del backend (arqui-user-ms, etc.)
- Para construir el dashboard de administración con shadcn/ui

**¿Cuándo NO usarlo?**
- Para crear endpoints de backend (→ dev-java)
- Para decisiones de arquitectura de microservicios (→ arch21)
- Para tests del backend (→ qa)

**Output que produce:**
```
- Componentes React funcionales con hooks (useState, useEffect, custom hooks)
- Páginas y layouts (routes/, components/layout/)
- TanStack Router con beforeLoad guards para proteger rutas autenticadas
- Zustand store de autenticación (token JWT, usuario, isAdmin, timer expiración)
- TanStack Query hooks (useQuery / useMutation por feature)
- shadcn/ui + Tailwind CSS v4
- Services de llamadas HTTP con Axios + interceptores JWT + refresh
- Variables de entorno (VITE_API_BASE_URL)
```

**Ejemplo de uso:**
```
@react-expert Crea un componente UserTable que consuma GET /api/users con paginación
@react-expert Añade un guard en /cms que redirija al home si el usuario no es ADMIN
@react-expert Implementa el formulario de edición de usuario con react-hook-form + zod
```

---

## Las 3 Skills de Proyecto

Las skills se invocan como slash commands y funcionan de forma autónoma.

### `/arch-review`
**Cuándo:** Antes de hacer merge, o cuando sospechas que alguien violó la arquitectura hexagonal.

```
/arch-review
```
Busca automáticamente: imports de Spring en domain, `@Entity` fuera de infrastructure, nomenclatura incorrecta de adapters, Controllers sin interfaz OpenAPI.

Reporta con niveles: **CRÍTICO / IMPORTANTE / MENOR**

---

### `/gen-domain`
**Cuándo:** Después de que arch21 ha diseñado el dominio, para generar el código Java 21 completo del módulo domain.

```
/gen-domain
```
Genera: Aggregate Roots, Value Objects (Records), estados con Sealed Classes, Domain Events (Records), ports de casos de uso (UseCase interfaces), ports de repositorios.

Regla invariable: **CERO dependencias de framework** en el código generado.

---

### `/decision-tree`
**Cuándo:** Al empezar un nuevo servicio o cuando el equipo debate si necesita multi-módulo.

```
/decision-tree
```
Hace preguntas sobre: número de casos de uso, tamaño del equipo, riqueza del dominio. Produce una recomendación con justificación y tabla de costes reales de cada opción.

---

## Flujos de trabajo

### Flujo Backend (microservicio Java)

```
1. ANÁLISIS
   @analyst → Event Storming + Bounded Contexts + Casos de uso

2. ARQUITECTURA
   @arch21 → Decisión multi-módulo + Diseño Ports & Adapters
   /decision-tree → Si hay dudas sobre multi-módulo vs single

3. DOMINIO
   /gen-domain → Genera el módulo domain Java 21 completo

4. IMPLEMENTACIÓN
   @dev-java → Adapters REST, JPA, Kafka + configuración Spring

5. CALIDAD
   @qa → Tests unitarios + ArchUnit + Testcontainers + PIT

6. REVISIÓN FINAL
   /arch-review → Verifica que nadie violó la arquitectura
```

### Flujo Frontend (arqui-web React 19)

```
1. ANÁLISIS
   @analyst → Casos de uso del usuario, pantallas, flujos de navegación

2. ARQUITECTURA
   @arch21 → Qué APIs necesita el frontend + decisiones de estado

3. IMPLEMENTACIÓN
   @react-expert → Componentes, rutas TanStack Router, Zustand store, TanStack Query hooks

4. CONEXIÓN CON BACKEND
   @dev-java → Endpoints que el frontend necesita (si no existen)
   @react-expert → Sustituye mocks por llamadas reales a la API

5. REVISIÓN FINAL
   /arch-review → Si hay lógica de negocio en el frontend que no debería estar ahí
```

---

## Referencia rápida

| Quiero... | Usa |
|-----------|-----|
| Entender el negocio y el dominio | `@analyst` |
| Decidir arquitectura y estructura | `@arch21` |
| Saber si necesito multi-módulo | `/decision-tree` |
| Generar código del módulo domain | `/gen-domain` |
| Implementar adapters REST/JPA/Kafka | `@dev-java` |
| Crear componentes o páginas React | `@react-expert` |
| Configurar login/router/Zustand en React | `@react-expert` |
| Conectar el frontend a una API REST | `@react-expert` |
| Escribir tests o ArchUnit | `@qa` |
| Verificar que la arquitectura está limpia | `/arch-review` |
