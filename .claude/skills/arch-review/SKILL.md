---
name: arch-review
description: Use when reviewing Java/Spring Boot code to verify it respects Hexagonal Architecture, Ports & Adapters naming, and multi-module boundaries. Use before merging or when you suspect architecture violations.
---

# Arch Review — Revisión Arquitectónica ARCH-21

Revisa el código seleccionado o indicado y evalúa si respeta la arquitectura hexagonal con criterio senior.

## Checklist de revisión

### 1. Límites de módulo

- ¿El módulo `domain` tiene dependencias de Spring, JPA o Kafka? → **VIOLACIÓN GRAVE**
- ¿Hay `@Entity` fuera de `infrastructure/adapter/out/persistence`? → **VIOLACIÓN GRAVE**
- ¿El módulo `application` importa de `infrastructure`? → **VIOLACIÓN**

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
