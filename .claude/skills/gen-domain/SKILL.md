---
name: gen-domain
description: Use when you need to generate Java 21 domain model code for a microservice: Aggregate Roots, Value Objects with Records, Sealed Classes for states, Domain Events, and Use Case ports following Hexagonal Architecture.
---

# Gen Domain — Generador de Dominio Java 21

Genera la estructura completa del módulo `domain` para el agregado indicado.

## Inputs necesarios

Antes de generar, identifica:
- **Nombre del agregado** (ej: `Order`, `Payment`, `User`)
- **Value Objects** del agregado (ej: `OrderId`, `Money`, `Address`)
- **Estados del ciclo de vida** (ej: Pending → Confirmed → Shipped → Cancelled)
- **Casos de uso** (ej: CreateOrder, CancelOrder, ConfirmPayment)
- **Eventos de dominio** (ej: OrderCreated, OrderCancelled)
- **Puertos de salida** necesarios (ej: OrderRepository, PaymentGateway)

Si no se especifican, pregunta antes de generar.

## Estructura a generar

```
{servicio}-domain/src/main/java/com/{empresa}/{servicio}/
├── model/
│   ├── {Aggregate}.java          ← Aggregate Root
│   ├── {Aggregate}Id.java        ← Value Object (record)
│   ├── {ValueObject}.java        ← Value Objects adicionales (records)
│   └── {Aggregate}Status.java    ← Sealed interface con estados
├── port/
│   ├── in/
│   │   └── {UseCase}.java        ← Interface por caso de uso
│   └── out/
│       ├── {Aggregate}Repository.java
│       └── {ExternalPort}.java
├── service/
│   └── {Aggregate}DomainService.java  ← Solo si hay lógica que no encaja en el Aggregate
└── event/
    └── {Aggregate}{Action}Event.java  ← Records Java 21
```

## Plantillas de código

### Value Object (Record)
```java
public record {Name}(Type value) {
    public {Name} {
        Objects.requireNonNull(value, "{Name} required");
        // validaciones adicionales
    }
    public static {Name} generate() { return new {Name}(/* factory */); }
    public static {Name} of(String value) { return new {Name}(/* parse */); }
}
```

### Sealed Interface de Estados
```java
public sealed interface {Aggregate}Status
    permits {Aggregate}Status.State1, {Aggregate}Status.State2 {

    record State1(Instant occurredAt) implements {Aggregate}Status {}
    record State2(Instant occurredAt, String reason) implements {Aggregate}Status {}
}
```

### Domain Event (Record)
```java
public record {Aggregate}{Action}Event({Aggregate}Id id, Instant occurredOn) {
    public {Aggregate}{Action}Event({Aggregate}Id id) {
        this(id, Instant.now());
    }
}
```

### Use Case Port (Interface)
```java
public interface {Action}{Aggregate}UseCase {
    {Aggregate} execute({Action}{Aggregate}Command command);
}
```

## Reglas invariables

- El módulo `domain` tiene **CERO dependencias de framework** en su `pom.xml`
- Nunca `@Entity`, `@Service`, `@Component` en ningún fichero de este módulo
- Los Value Objects son **siempre inmutables** — usar `record` o clase `final`
- Los Domain Events son **siempre `record`**
- El switch sobre `sealed interface` debe ser **exhaustivo** — el compilador lo garantiza

## Proceso

1. Confirma los inputs con el usuario si faltan
2. Genera el código completo y compilable para cada fichero
3. Indica en qué `pom.xml` añadir dependencias (solo `junit`, nada de Spring)
4. Señala qué lógica de negocio debería ir en el Aggregate vs en un DomainService
