# Patrones de mensajería Kafka en Arqui

Este documento explica el **porqué** de las decisiones de mensajería del monorepo. El **qué**
implementa cada micro (topics, eventos, tablas) vive en
[architecture.md](architecture.md#comunicación-asíncrona-eventos--order-ms-ya-produce-y-consume);
aquí no se repite, solo se enlaza.

---

## 0. Mapa de tópicos: quién produce, quién consume

```mermaid
flowchart TD
    PR["product-ms<br/>outbox + relay"]
    TP1[("arqui.product.events<br/>key = productId")]
    OC["order-ms<br/>grupo: order-ms"]
    OR["order-ms<br/>outbox + relay"]
    TP2[("arqui.order.events<br/>key = orderId")]
    NC["notification-ms<br/>grupo: notification-ms<br/>offset: earliest"]
    BC["billing-ms<br/>grupo: billing-ms<br/>offset: latest"]

    DLQ1[["arqui.order.dlq.product-events"]]
    DLQ2[["arqui.notification.dlq.order-events"]]
    DLQ3[["arqui.billing.dlq.order-events"]]

    PR -->|"ProductPublished, ProductUpdated,<br/>PriceChanged, ProductDiscontinued"| TP1
    TP1 --> OC
    OC -.->|mismo servicio, también publica| OR
    OR -->|"OrderPaid v2, OrderExpired v1,<br/>OrderShipped v1, OrderDelivered v1"| TP2
    TP2 --> NC
    TP2 --> BC

    OC -.->|venenoso| DLQ1
    NC -.->|venenoso| DLQ2
    BC -.->|venenoso| DLQ3

    classDef topic fill:#E1F5EE,stroke:#0F6E56,color:#04342C;
    classDef svc fill:#EEEDFE,stroke:#534AB7,color:#26215C;
    classDef dlq fill:#F1EFE8,stroke:#888780,color:#2C2C2A,stroke-dasharray: 3 3;
    class TP1,TP2 topic;
    class PR,OC,OR,NC,BC svc;
    class DLQ1,DLQ2,DLQ3 dlq;
```

Dos tópicos, tres grupos de consumidores. Los tres consumidores comparten el mismo patrón
(deserialización `String` + parseo manual del envelope + `DefaultErrorHandler` con
`DeadLetterPublishingRecoverer` a su propia DLQ), pero difieren en dos puntos deliberados:

- **`auto-offset-reset`**: order-ms y notification-ms arrancan en `earliest`; billing-ms
  arranca en `latest` (F4B-A2) — no se facturan retroactivamente pedidos pagados antes de su
  despliegue.
- **`OrderExpired`**: notification-ms y billing-ms lo ignoran con ack. Desde la fase 5,
  notification-ms procesa `OrderPaid` **y** `OrderShipped`/`OrderDelivered` (push web SSE);
  billing-ms sigue solo con `OrderPaid`. Si algún día les importa un evento nuevo de
  `arqui.order.events`, nada les avisará — el parseo del envelope descarta en silencio lo
  que no reconoce.

Detalle de eventos, tablas y JSON Schema por micro: [architecture.md](architecture.md#comunicación-asíncrona-eventos--order-ms-ya-produce-y-consume).

---

## 1. Por qué Outbox y no `KafkaTemplate` directo

### El problema: doble escritura sin transacción compartida

Un caso como "marcar el pedido como PAID y publicar `OrderPaid`" toca dos sistemas —
Postgres y Kafka — que no comparten transacción. Publicar antes o después del commit de BD
deja una ventana de inconsistencia:

- Commit en BD → crash antes de publicar → el pedido queda PAID pero **nadie se entera**
  (notification-ms nunca manda el email).
- Publicar primero → rollback de BD → se anunció un pago **que no existe**.

Las transacciones de Kafka (`transactional.id`) no arreglan esto: coordinan producciones
**dentro** de Kafka, no un commit de Postgres con un `send` a Kafka.

### La solución: una sola transacción local + relay asíncrono

```mermaid
flowchart TD
    subgraph TX["Transacción única (Postgres)"]
        direction TB
        U["UPDATE orders<br/>SET status = 'PAID'"]
        I["INSERT INTO outbox<br/>(event_id, payload, ...)"]
    end
    R["OutboxRelay (@Scheduled)<br/>poll cada N ms"]
    K[("Kafka")]

    TX -->|"commit atómico:<br/>las dos filas o ninguna"| R
    R -->|marca published| K

    classDef tx fill:#EEEDFE,stroke:#534AB7,color:#26215C;
    classDef relay fill:#E1F5EE,stroke:#0F6E56,color:#04342C;
    classDef kafka fill:#F1EFE8,stroke:#888780,color:#2C2C2A;
    class U,I tx;
    class R relay;
    class K kafka;
```

Si el relay muere a medias, las filas pendientes siguen en la tabla y se publican al
siguiente ciclo: **at-least-once garantizado**. La contrapartida es que el consumidor puede
recibir duplicados — por eso el patrón siempre va acompañado de idempotencia en el otro
extremo (tabla `processed_events`, dedupe por `eventId`; ver `design.md` de cada micro). Un
outbox sin consumidor idempotente es el patrón a medias.

### Criterio de cuándo usar cada uno

| | Outbox + relay | `KafkaTemplate` directo |
|---|---|---|
| **Cuándo** | El evento debe ser consistente con un commit de BD: si la BD dice PAID, el evento *tiene* que salir; si hay rollback, *no puede* salir | El evento no reconcilia estado de BD, o perder uno en un crash es tolerable (telemetría, métricas de negocio) |
| **Coste** | Tabla outbox + relay + latencia de polling + limpieza de filas publicadas | Ninguno extra — un `send()` |
| **En este repo** | `ProductPublished`, `PriceChanged`, `OrderPaid`, `OrderExpired` — todos mueven stock o dinero | Ningún caso todavía |

Todos los eventos publicados hoy en el monorepo son del primer tipo: la decisión de usar
Outbox en product-ms y order-ms (`arch21`, fase 1) es la correcta y no debería revisarse sin
que aparezca un evento del segundo tipo.

> Si el polling del relay se quedara corto en throughput o latencia, el siguiente escalón es
> CDC (Debezium leyendo el WAL de Postgres) en vez de polling — pero es infraestructura
> adicional (Kafka Connect) que no se justifica a la escala de
> [design-drivers.md](design-drivers.md).

---

## 2. Por qué serialización manual (`JsonMapper`) y no `JacksonJsonSerializer`/`Deserializer`

El (de)serializer automático de spring-kafka bindea el mensaje directamente contra una clase
Java del productor o del consumidor. Para eventos **entre servicios** eso trae dos problemas:

1. **El contrato de red queda acoplado a la jerarquía de clases.** Renombrar un campo de un
   record rompe a todos los consumidores sin tocar "nada de Kafka".
2. **Evolución de esquema incómoda.** El envelope versionado del monorepo (`eventId`,
   `schemaVersion`, `occurredOn`, `payload`) necesita mirar la versión **antes** de
   deserializar el payload — para poder mandar al DLQ lo que no se reconoce
   (`schemaVersion` desconocida). Con un binding automático no hay ese punto natural.

Por eso `OrderEventJsonMapper` / `ProductEventEnvelope` mapean a mano con `JsonMapper`
(Jackson 3, `tools.jackson`): la fuente de verdad del contrato es el **JSON Schema en
`contracts/`**, no una clase Java — coherente con el API-first que ya se sigue en REST
(ver [conventions.md](conventions.md#api-first)). Los tests de contrato de productor/consumidor
validan contra ese schema.

**Cuándo sí usar el deserializer automático:** mensajería interna de una sola aplicación,
prototipos, o material didáctico (la skill `kafka-curso` lo enseña porque su contexto es
justamente ese). Si alguna vez se usa en este repo, debe envolverse en
`ErrorHandlingDeserializer` — sin él, un payload venenoso deja el listener en bucle infinito.

> Alternativa seria para evolución de esquema: Avro + Confluent Schema Registry (enforcement
> de compatibilidad en el broker). Para 6 micros y equipo de 1, es infraestructura extra que
> el envelope versionado + JSON Schema ya cubre al 80% del beneficio con el 20% del coste.

---

## 3. Convención de paquetes: `messaging/{outbox,consumer}`

product-ms, order-ms y notification-ms agrupan el código Kafka en
`infrastructure/messaging/{outbox,consumer}` (por capacidad técnica), no en
`infrastructure/adapter/{in,out}/kafka` (por dirección del puerto, como enseña `kafka-curso`).
Es un empate técnico entre dos convenciones igual de válidas; se mantiene `messaging/` por
consistencia entre los tres micros que ya lo usan — migrar el naming ahora sería un refactor
sin beneficio de comportamiento. Un micro nuevo desde cero podría elegir cualquiera de las
dos, pero uno que ya tiene hermanos con `messaging/` debe seguir esa convención, no inventar
una tercera.

---

## 4. Dependencia: `spring-boot-starter-kafka`, no `spring-kafka` a secas

Los tres micros con Kafka declaran el **starter de Boot 4**, y es lo correcto:

```
spring-boot-starter-kafka
├── spring-kafka              ← la librería: KafkaTemplate, @KafkaListener, serializers…
├── spring-boot-kafka         ← el módulo de AUTOCONFIGURACIÓN de Boot 4
└── spring-boot-starter       ← base de Boot
```

En **Boot 3** la autoconfiguración vivía en el monolito `spring-boot-autoconfigure` (siempre
presente): bastaba `org.springframework.kafka:spring-kafka` para que Boot regalara el
`KafkaTemplate` y el binding de `spring.kafka.*`. En **Boot 4** ese monolito se troceó por
tecnología, y la autoconfiguración de Kafka vive en `spring-boot-kafka` — que **no** llega
solo por tener `spring-kafka` en el classpath.

Consecuencia con solo `spring-kafka` en Boot 4:

- `@EnableKafka` + factories declaradas por código → funciona (spring-kafka puro, Boot no
  interviene). Así sobrevive el material del curso (`kafka-curso`), que las declara a mano
  con fines didácticos.
- Confiar en la autoconfiguración → **falla en silencio**: no hay bean `KafkaTemplate`
  inyectable y todo el `spring.kafka.*` del `application.yml` se ignora sin warning.

Es el **mismo gotcha de modularización de Boot 4** ya cazado dos veces en este repo:
`liquibase-core` sin `spring-boot-liquibase` (ver [liquibase.md](liquibase.md)) y
`RestClient.Builder` sin `spring-boot-restclient` (fase 3, notification-ms). La firma
siempre es igual: la librería está, la autoconfiguración no, y nada avisa.

**Regla para micros nuevos**: usar el starter y configurar por propiedades (la
recomendación oficial de Boot); no declarar `ProducerFactory`/`ConsumerFactory`/factories
por código salvo necesidad real de configuración que las propiedades no cubran.
