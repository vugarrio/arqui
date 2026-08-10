---
name: arch-review
description: Use when reviewing Java/Spring Boot code to verify it respects Hexagonal Architecture, Ports & Adapters naming, and multi-module boundaries. Use before merging or when you suspect architecture violations.
---

# Arch Review — Revisión Arquitectónica ARCH-21

Revisa el código seleccionado o indicado y evalúa si respeta la arquitectura hexagonal con criterio senior.

## Checklist de revisión

### 1. Límites de módulo

- ¿El módulo `domain` tiene dependencias de Spring, JPA o Kafka? → **VIOLACIÓN GRAVE**
- ¿Hay entidades de persistencia (`@Entity` JPA o `@Table` de Spring Data JDBC) fuera del
  submódulo de persistencia (`*-infrastructure-persistence-jdbc` o el del propio adapter, como
  `payment/persistence` en order-ms)? → **VIOLACIÓN GRAVE**
- ¿El módulo `application` importa de `infrastructure`? → **VIOLACIÓN**
- **Submódulos de infrastructure** (convención de los 5 micros, ver
  [docs/conventions.md](../../../docs/conventions.md)): ¿código nuevo de un adapter metido en el
  submódulo de otro (p. ej. un consumer Kafka en `-rest`)? → **VIOLACIÓN**. ¿Dependencia entre
  submódulos nueva que crea un ciclo o no está declarada en el POM? → **VIOLACIÓN GRAVE**
  (si dos submódulos necesitan lo mismo, se extrae — patrón `-api` de order-ms)

### 2. Nomenclatura Ports & Adapters

| Patrón | ✅ Correcto | ❌ Incorrecto |
|--------|------------|---------------|
| Puerto de entrada | `CreateOrderUseCase` | `OrderService`, `IOrderService` |
| Puerto de salida | `OrderRepository` | `OrderDao`, `IOrderDao` |
| Adapter de entrada | `OrderController` | - |
| Adapter de salida | `JpaOrderRepository` | `OrderRepositoryImpl` |

### 3. Java 21 en dominio

- ¿Los Value Objects usan `record`? (si no, ¿por qué no?)
- ¿Los estados del agregado usan `sealed interface`?
- ¿Los Domain Events son `record`?

### 4. API-First

- ¿El Controller implementa una interfaz generada por openapi-generator?
- ¿El contrato (`.yaml`) existe antes que el Controller?

### 5. Criterio senior

Para cada violación encontrada, reporta:
1. **Qué** está mal (con ruta de fichero y línea si es posible)
2. **Por qué** es un problema (impacto real, no dogma)
3. **Cómo** corregirlo con código concreto
4. **Coste** de corregirlo ahora vs dejarlo

## Proceso

1. Lee los ficheros del módulo indicado con `Glob` y `Read`
2. Busca violaciones con `Grep` (patterns: `@Entity`, `import org.springframework`, `import javax.persistence`)
3. Reporta con el formato: **CRÍTICO / IMPORTANTE / MENOR**
4. Si no hay violaciones, dilo sin aplausos — solo confirma que cumple
