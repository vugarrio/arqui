---
description: Guía de referencia sobre inmutabilidad, Pattern Matching, Records y Virtual Threads para el dominio.
---

# Java 21: Mejores Prácticas en el Dominio (ARCH-21)

Esta skill define cómo debe usarse Java 21 dentro de los módulos `domain` y `application` en un microservicio de Arquitectura Hexagonal.

## 1. Records como Value Objects (VO)
Los Records son el estándar para los Value Objects. Deben ser inmutables e incluir validaciones en el constructor compacto.

```java
public record Price(BigDecimal amount, Currency currency) {
    public Price {
        Objects.requireNonNull(amount, "'amount' no puede ser null");
        Objects.requireNonNull(currency, "'currency' no puede ser null");
        if (amount.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("El precio no puede ser negativo");
        }
    }

    // Comportamiento del dominio
    public Price add(Price other) {
        if (!this.currency.equals(other.currency)) {
            throw new IllegalArgumentException("Monedas incompatibles");
        }
        return new Price(this.amount.add(other.amount), this.currency);
    }
}
```

## 2. Sealed Interfaces para Estados (Domain States)
El estado de las entidades complejas (ej. `Order`, `Payment`) debe modelarse usando `sealed interfaces`. Esto fuerza al compilador a garantizar la exhaustividad en los `switch`.

```java
public sealed interface OrderStatus 
    permits OrderStatus.Pending, OrderStatus.Paid, OrderStatus.Shipped, OrderStatus.Cancelled {
    
    record Pending(Instant expirationDate) implements OrderStatus {}
    record Paid(Instant paymentDate, String transactionId) implements OrderStatus {}
    record Shipped(String trackingNumber) implements OrderStatus {}
    record Cancelled(String reason) implements OrderStatus {}
}
```

## 3. Switch Expressions y Pattern Matching
Usa el `switch` exhaustivo con Pattern Matching para reaccionar a estados o polimorfismo sin necesidad de casteos (`instanceof`).

```java
public String determineNextAction(OrderStatus status) {
    return switch (status) {
        case OrderStatus.Pending p -> "Esperando pago. Expira: " + p.expirationDate();
        case OrderStatus.Paid p -> "Pago " + p.transactionId() + " confirmado. Preparar envío.";
        case OrderStatus.Shipped s -> "Enviado. Tracking: " + s.trackingNumber();
        case OrderStatus.Cancelled c -> "Cancelado por: " + c.reason();
    }; // NO hay default; el compilador verifica la exhaustividad.
}
```

## 4. Virtual Threads (Project Loom)
En Spring Boot 3.2+, delega la concurrencia I/O bound a los hilos virtuales. 
**No uses Virtual Threads para tareas CPU-bound** (como encriptación pesada o procesamiento masivo en memoria) — para eso sigue usando el ForkJoinPool o threads del SO.

Actívalo en las propiedades del módulo `bootstrap` (`application.yml`):
```yaml
spring:
  threads:
    virtual:
      enabled: true
```
