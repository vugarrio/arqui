---
name: kafka-curso
description: |
  Spring for Apache Kafka tal como se enseña en el Curso Kafka Básico, con las
  versiones reales del curso: Spring Boot 4.0.x, Java 21 y Jackson 3 (tools.jackson).
  Cubre productor y consumidor con KafkaTemplate y @KafkaListener, serialización JSON
  con JacksonJsonSerializer/JacksonJsonDeserializer, seguridad SASL/PLAIN,
  particiones con clave + grupos de consumidores, gestión de errores (acks/idempotencia
  en el productor, DefaultErrorHandler + DLT + @RetryableTopic en el consumidor),
  formatos de mensaje (JSON vs Avro + Confluent Schema Registry), observabilidad
  (Micrometer Observation: trazas, métricas, Actuator) y testing con @EmbeddedKafka.

  USE WHEN: se vaya a implementar mensajería con Kafka, aplicando lo enseñado en el curso
  (Spring Boot 4 / Java 21 / Jackson 3 tools.jackson). Cubre productor/consumidor con
  KafkaTemplate y @KafkaListener, serialización JSON o Avro (Schema Registry), seguridad
  SASL, particiones y grupos, gestión de errores (acks, idempotencia, DefaultErrorHandler,
  DLT, @RetryableTopic), observabilidad (Micrometer/tracing/Actuator) y @EmbeddedKafka.
  También cuando el usuario mencione el "curso kafka" o "kafka-curso-basico".

  DO NOT USE FOR: Spring Boot 2/3 con Jackson 2 (com.fasterxml) - usa la skill `spring-kafka`,
  Kafka puro sin Spring, RabbitMQ. Tampoco para eventos de dominio de ESTE monorepo (product-ms,
  order-ms, notification-ms) que deban ser consistentes con un commit de BD: esos usan
  Outbox + relay (nunca KafkaTemplate directo) y serialización manual JsonMapper contra JSON
  Schema (nunca JacksonJsonSerializer/Deserializer ni Avro) - ver docs/messaging-patterns.md.
  Esta skill sirve solo para material puramente didáctico del curso o mensajería que NO
  necesite esas garantías.
allowed-tools: Read, Grep, Glob, Write, Edit
---
# Kafka Curso (Spring Boot 4 · Java 21 · Jackson 3) - Quick Reference

> **Base del curso**: Spring Boot `4.0.3`, Java `21`, `spring-kafka` gestionado por
> Boot 4, Lombok `1.18.38`. La serialización JSON usa **Jackson 3** (paquete
> `tools.jackson.*`), no Jackson 2 (`com.fasterxml.jackson`).
>
> **Arquitectura del curso**: hexagonal. Los adaptadores Kafka viven en
> `infrastructure/adapter/{in,out}/kafka` y la config en `infrastructure/config`.
>
> Para los patrones genéricos (con Jackson 2) ver la skill `spring-kafka`. Esta skill
> refleja el código **real** de `kafka-curso-basico/practicas/solucion-*`.
>
> ⚠️ **Para eventos de dominio de este monorepo** (product-ms, order-ms, notification-ms)
> NO uses el productor/consumidor directo de esta skill: el repo exige patrón Outbox + relay
> y serialización manual `JsonMapper` contra JSON Schema versionado — ver
> [docs/messaging-patterns.md](../../../docs/messaging-patterns.md). Esta skill es material
> didáctico del curso, no la convención de producción del proyecto.

## Dependencies

```xml
<parent>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-parent</artifactId>
    <version>4.0.3</version>
</parent>

<properties>
    <java.version>21</java.version>
</properties>

<dependencies>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-web</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.kafka</groupId>
        <artifactId>spring-kafka</artifactId>
    </dependency>
    <dependency>
        <groupId>org.springframework.kafka</groupId>
        <artifactId>spring-kafka-test</artifactId>
        <scope>test</scope>
    </dependency>
</dependencies>
```

> **Jackson 3**: en Boot 4 el `ObjectMapper` por defecto es `tools.jackson.databind.ObjectMapper`.
> Spring Kafka aporta `JacksonJsonSerializer` / `JacksonJsonDeserializer`
> (paquete `org.springframework.kafka.support.serializer`), que sustituyen a los
> antiguos `JsonSerializer` / `JsonDeserializer` de Jackson 2.

## Configuration

> 🔭 **REGLA POR DEFECTO: observabilidad SIEMPRE activada**. Al implementar Kafka con
> esta skill, incluye **siempre** la observabilidad de la práctica 10 salvo que el
> usuario la rechace explícitamente: `observation-enabled: true` en `listener` y
> `template`, Actuator + Micrometer tracing, y el `traceId` en el patrón de log. Así el
> `traceId` se propaga productor→consumidor sin código manual. Los ejemplos de abajo ya
> la traen activada. Detalle completo en *"Observabilidad — práctica 10"*; teoría del
> curso: `docs/dia-3/07-practica-observabilidad.md`.
>
> ⚠️ Como el curso declara las factories/`KafkaTemplate` **por código**, la propiedad
> `observation-enabled` **no** la aplica Boot sola: hay que cablearla a mano en el
> `@Configuration` (`setObservationEnabled(...)`, ver práctica 06). Con autoconfiguración
> por propiedades (sin factories a mano) basta el `application.yml`.

### application.yml (base)
```yaml
spring:
  application:
    name: kafka-producer
  kafka:
    bootstrap-servers: localhost:9092
    # ✅ Observabilidad ON por defecto (trazas automáticas productor/consumidor) — práctica 10
    listener:
      observation-enabled: true
    template:
      observation-enabled: true
    producer:
      key-serializer: org.apache.kafka.common.serialization.StringSerializer
      value-serializer: org.apache.kafka.common.serialization.StringSerializer
    consumer:
      group-id: order-service-group
      auto-offset-reset: earliest
      key-deserializer: org.apache.kafka.common.serialization.StringDeserializer
      value-deserializer: org.apache.kafka.common.serialization.StringDeserializer

kafka:
  topic:
    orders: orders

server:
  port: 8081

# ✅ Observabilidad ON por defecto — Actuator + tracing (ver "Observabilidad — práctica 10")
management:
  tracing:
    enabled: true
    sampling:
      probability: 1.0          # 100% en desarrollo; baja a 0.1 / 0.01 en producción
  endpoints:
    web:
      exposure:
        include: health,metrics,prometheus
  endpoint:
    health:
      show-details: always

logging:
  pattern:
    console: "%d{HH:mm:ss.SSS} [%thread] [traceId=%mdc{traceId:-}] %-5level %logger{36} - %msg%n"
```

> El curso (práctica 06) serializa el POJO a **JSON String** con el `ObjectMapper` de
> Jackson 3 y lo envía con `StringSerializer`; el consumidor recibe el `String` y
> deserializa con el mismo `ObjectMapper`. Así no hay (de)serializadores JSON a nivel
> de Kafka ni cabeceras de tipo, y productor/consumidor quedan desacoplados.
>
> *(Alternativa tipada: las prácticas 02/03 usan `JacksonJsonSerializer` /
> `JacksonJsonDeserializer` con `noTypeInfo()` / `setUseTypeHeaders(false)`.)*

> ❓ **PREGUNTA OBLIGATORIA antes de implementar la serialización**: el curso ofrece
> **dos formatos** y la elección cambia dependencias, configuración e infraestructura.
> Antes de generar el código de (de)serialización, **pregunta al usuario cuál quiere**:
>
> - **JSON** → más **sencillo**, sin infraestructura extra, y el mensaje **se ve** en
>   texto plano (kafka-ui, consola, logs). Sin schema obligatorio ni evolución controlada.
> - **Avro + Schema Registry** → requiere **terceros** (Confluent Schema Registry) y el
>   mensaje **no se ve** (es binario), pero da schema obligatorio, evolución controlada
>   y mensajes más compactos.
>
> Detalle y comparativa completa en *"Formatos de mensaje: JSON vs Avro — práctica 09"*
> (más abajo). Teoría del curso: `docs/dia-3/04-teoria-formatos-mensajes.md`.

## Producer Pattern — práctica 06

> 📌 **Enfoque del curso vs. recomendación oficial**: Spring Boot **autoconfigura**
> `KafkaTemplate` y el listener container factory a partir de las propiedades
> `spring.kafka.*`, y la [doc oficial](https://docs.spring.io/spring-boot/reference/messaging/kafka.html)
> **recomienda configurar por propiedades** en lugar de definir `ProducerFactory` /
> `ConsumerFactory` a mano. El curso las declara **por código** con fines **didácticos**
> (ver las piezas internas y controlar Jackson 3). En producción suele bastar con
> `spring.kafka.producer.*` / `spring.kafka.consumer.*` en el `application.yml` y dejar
> que Boot autoconfigure el resto.

### Configuración (productor y consumidor, basados en String)
```java
@Configuration
@EnableKafka
public class KafkaConfiguration {

    @Bean
    public ProducerFactory<String, String> producerFactory(
            @Value("${spring.kafka.bootstrap-servers}") String bootstrapServers) {

        Map<String, Object> props = new HashMap<>();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        return new DefaultKafkaProducerFactory<>(props);
    }

    @Bean
    public KafkaTemplate<String, String> kafkaTemplate(
            ProducerFactory<String, String> pf,
            @Value("${spring.kafka.template.observation-enabled:true}") boolean observationEnabled) {
        KafkaTemplate<String, String> template = new KafkaTemplate<>(pf);
        // Observabilidad ON por defecto: necesario cablearla porque el bean es por código
        template.setObservationEnabled(observationEnabled);
        return template;
    }

    @Bean
    public ConsumerFactory<String, String> consumerFactory(
            @Value("${spring.kafka.bootstrap-servers}") String bootstrapServers,
            @Value("${spring.kafka.consumer.group-id:default-group}") String groupId,
            @Value("${spring.kafka.consumer.auto-offset-reset:latest}") String autoOffsetReset) {

        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ConsumerConfig.GROUP_ID_CONFIG, groupId);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, autoOffsetReset);
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        return new DefaultKafkaConsumerFactory<>(props);
    }

    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, String> kafkaListenerContainerFactory(
            ConsumerFactory<String, String> consumerFactory,
            @Value("${spring.kafka.listener.observation-enabled:true}") boolean observationEnabled) {

        ConcurrentKafkaListenerContainerFactory<String, String> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(consumerFactory);
        // Observabilidad ON por defecto en el consumidor (trazas automáticas)
        factory.getContainerProperties().setObservationEnabled(observationEnabled);
        return factory;
    }
}
```

### Publicador (serializa con ObjectMapper de Jackson 3, key = orderId)
```java
@Component
public class KafkaOrderPublisher implements OrderEventPublisher {

    private static final Logger log = LoggerFactory.getLogger(KafkaOrderPublisher.class);

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final ObjectMapper objectMapper;   // tools.jackson.databind.ObjectMapper
    private final String topic;

    public KafkaOrderPublisher(KafkaTemplate<String, String> kafkaTemplate,
                               ObjectMapper objectMapper,
                               @Value("${kafka.topic.orders}") String topic) {
        this.kafkaTemplate = kafkaTemplate;
        this.objectMapper = objectMapper;
        this.topic = topic;
    }

    @Override
    public void publish(OrderEvent event) {
        try {
            String message = objectMapper.writeValueAsString(event);
            // La key (orderId) determina la partición -> orden por pedido
            kafkaTemplate.send(topic, event.getOrderId().toString(), message);
            log.info("Evento de pedido enviado al topic '{}': {}", topic, message);
        } catch (JacksonException e) {   // tools.jackson.core.JacksonException
            throw new RuntimeException("Error serializando el evento de pedido", e);
        }
    }
}
```

## Consumer Pattern — práctica 06 (versión recomendada)

```java
@Component
public class KafkaStockConsumer {

    private static final Logger log = LoggerFactory.getLogger(KafkaStockConsumer.class);

    private final ProcessOrderEventUseCase processOrderEventUseCase;
    private final ObjectMapper objectMapper;   // tools.jackson.databind.ObjectMapper

    public KafkaStockConsumer(ProcessOrderEventUseCase processOrderEventUseCase, ObjectMapper objectMapper) {
        this.processOrderEventUseCase = processOrderEventUseCase;
        this.objectMapper = objectMapper;
    }

    @KafkaListener(topics = "${kafka.topic.orders}",
                   groupId = "${spring.kafka.consumer.group-id}")
    public void consume(String message) {
        log.info("Mensaje recibido en stock-consumer: {}", message);
        OrderEvent event = objectMapper.readValue(message, OrderEvent.class);
        processOrderEventUseCase.process(event);
        // NO se captura la excepción: se deja propagar para que el error handler
        // del contenedor aplique reintentos y, finalmente, la DLT (ver práctica 08).
    }
}
```

> ⚠️ **Divergencia con el código literal del curso**: en `solucion-06` el listener
> envuelve `readValue`/`process` en `try { ... } catch (JacksonException e) { log.error(...) }`,
> **sin relanzar**. Eso descarta en silencio los mensajes que fallan (sin reintento ni DLT),
> que es un anti-patrón. La versión de arriba es la **recomendada**: deja propagar la
> excepción para que actúe el manejo de errores. El curso introduce ese manejo formal en
> la práctica 08.

## Security (SASL/PLAIN) — práctica 04

### application.yml
```yaml
spring:
  kafka:
    bootstrap-servers: localhost:9093
    properties:
      security.protocol: SASL_PLAINTEXT
      sasl.mechanism: PLAIN
      sasl.jaas.config: >
        org.apache.kafka.common.security.plain.PlainLoginModule required
        username="user"
        password="user-secret";
    producer:
      key-serializer: org.apache.kafka.common.serialization.StringSerializer
      value-serializer: org.apache.kafka.common.serialization.StringSerializer
    consumer:
      group-id: order-service-secure-group
      auto-offset-reset: earliest
      key-deserializer: org.apache.kafka.common.serialization.StringDeserializer
      value-deserializer: org.apache.kafka.common.serialization.StringDeserializer
```

### Las mismas propiedades por código (factories)
```java
@Bean
public ProducerFactory<String, String> producerFactory(
        @Value("${spring.kafka.bootstrap-servers}") String bootstrapServers,
        @Value("${spring.kafka.properties.security.protocol:SASL_PLAINTEXT}") String securityProtocol,
        @Value("${spring.kafka.properties.sasl.mechanism:PLAIN}") String saslMechanism,
        @Value("${spring.kafka.properties.sasl.jaas.config:}") String saslJaasConfig) {

    Map<String, Object> props = new HashMap<>();
    props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
    props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
    props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
    props.put(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG, securityProtocol);
    props.put(SaslConfigs.SASL_MECHANISM, saslMechanism);
    props.put(SaslConfigs.SASL_JAAS_CONFIG, saslJaasConfig);

    return new DefaultKafkaProducerFactory<>(props);
}
// El consumerFactory replica security.protocol / sasl.mechanism / sasl.jaas.config
```

> ⚠️ **Producción**: `SASL_PLAINTEXT` viaja en claro. Para entornos reales usa
> `SASL_SSL` y **externaliza las credenciales** (variables de entorno / secretos),
> nunca el `password` en el `application.yml` versionado. El curso usa
> `SASL_PLAINTEXT` por simplicidad en local (broker en `:9093`).

## Particiones y grupos de consumidores — práctica 06

Objetivo de la práctica: **la clave del mensaje decide la partición**, y los
**grupos** deciden el reparto/fan-out.

### Productor: la key reparte por partición
```java
// Misma orderId -> misma partición -> orden garantizado por pedido
kafkaTemplate.send(topic, event.getOrderId().toString(), message);
```

### Dos consumidores en grupos distintos (fan-out)
`order-producer` publica en `orders`; `stock-consumer` y `notification-consumer`
son aplicaciones separadas, **cada una con su propio `group-id`**, así que **ambas
reciben todos los mensajes**:

```yaml
# stock-consumer / notification-consumer
spring:
  application:
    name: stock-consumer            # y notification-consumer
  kafka:
    consumer:
      group-id: ${spring.application.name}-group   # group-id distinto por app
      auto-offset-reset: earliest
```

```java
@KafkaListener(topics = "${kafka.topic.orders}",
               groupId = "${spring.kafka.consumer.group-id}")
public void consume(String message) {
    OrderEvent event = objectMapper.readValue(message, OrderEvent.class);
    log.info("Mensaje recibido en stock-consumer: {}", message);
    processOrderEventUseCase.process(event);
}
```

**Reglas clave de particiones:**

| Concepto | Efecto |
|----------|--------|
| Misma **key** | Misma partición → orden preservado para esa key |
| Sin key (`null`) | Reparto round-robin / sticky → sin garantía de orden |
| Consumidores en el **mismo** group-id | Se reparten las particiones (escalado) |
| Consumidores en **distinto** group-id | Cada grupo recibe **todos** los mensajes (fan-out) |
| Nº de consumidores activos en un grupo | Como mucho = nº de particiones (el resto quedan ociosos) |

## Gestión de errores en el productor — práctica 07

### application.yml (durabilidad + idempotencia)
```yaml
spring:
  kafka:
    bootstrap-servers: localhost:9092
    producer:
      acks: all                         # confirma leader + ISR (máxima seguridad)
      retries: 3
      key-serializer: org.apache.kafka.common.serialization.StringSerializer
      value-serializer: org.apache.kafka.common.serialization.StringSerializer
      properties:
        enable.idempotence: true        # evita duplicados en reintentos (PID + secuencia)
        retry.backoff.ms: 1000
        delivery.timeout.ms: 60000      # cota total; debe ser >= request.timeout.ms + linger.ms
```

> ⚠️ **Constraint de Kafka**: `delivery.timeout.ms >= request.timeout.ms (def. 30000) + linger.ms`.
> Si activas `linger.ms`, **no** dejes `delivery.timeout.ms` en 30000 (fallaría al arrancar);
> el curso usa 60000. Con `enable.idempotence=true`, Kafka exige `acks=all`, `retries>0`
> y `max.in.flight.requests.per.connection<=5` (coherente con esta config).

### Envío con confirmación (síncrono) y callback
```java
String json = objectMapper.writeValueAsString(event);

CompletableFuture<SendResult<String, String>> future =
        kafkaTemplate.send(topic, event.getOrderId(), json);

future.whenComplete((result, ex) -> {
    if (ex != null) {
        log.error("Error enviando order {}: {}", event.getOrderId(), ex.getMessage(), ex);
    } else {
        log.info("Enviado: partition={}, offset={}",
                result.getRecordMetadata().partition(),
                result.getRecordMetadata().offset());
    }
});

// Espera la confirmación para GARANTIZAR la entrega (vuelve el envío bloqueante)
SendResult<String, String> result = future.get(10, TimeUnit.SECONDS);
```

| acks | Comportamiento | Riesgo |
|------|----------------|--------|
| `0` | Fire & forget, no espera | Puede perder mensajes |
| `1` | Confirma solo el leader | Pierde si el leader cae antes de replicar |
| `all` (`-1`) | Confirma leader + ISR | Máxima seguridad, mayor latencia |

## Gestión de errores en el consumidor — práctica 08

### application.yml (commit manual)
```yaml
spring:
  kafka:
    consumer:
      enable-auto-commit: false          # Spring gestiona el commit
      auto-offset-reset: latest
      key-deserializer: org.apache.kafka.common.serialization.StringDeserializer
      value-deserializer: org.apache.kafka.common.serialization.StringDeserializer
    listener:
      ack-mode: MANUAL_IMMEDIATE
```

> 📌 **Precisión**: en Spring Kafka `enable.auto.commit` ya es `false` por defecto
> (Spring commitea por lotes, `AckMode.BATCH`); el cliente Kafka *puro* sí lo trae a `true`.
> Aquí se fija `false` explícito + `MANUAL_IMMEDIATE` para controlar el commit a mano.

### DefaultErrorHandler + DLT (recomendado)
```java
@Configuration
public class KafkaConsumerConfig {

    private static final Logger log = LoggerFactory.getLogger(KafkaConsumerConfig.class);

    @Bean
    public DefaultErrorHandler errorHandler(KafkaTemplate<String, String> kafkaTemplate) {
        // Por defecto publica en <topic>.DLT, misma partición
        DeadLetterPublishingRecoverer recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate);

        FixedBackOff backOff = new FixedBackOff(1000L, 3L);   // 3 reintentos (4 entregas)
        DefaultErrorHandler handler = new DefaultErrorHandler(recoverer, backOff);

        // No reintentar errores deterministas: van directos a la DLT
        // (org.springframework.kafka.support.serializer.DeserializationException)
        handler.addNotRetryableExceptions(
                DeserializationException.class,
                ValidationException.class);

        log.info("Error handler: 3 reintentos (1s), DLT habilitada, no-retry en deserialización");
        return handler;
    }
}
```

> Spring Boot **autoconfigura** el listener container factory y le **inyecta este bean
> `DefaultErrorHandler`** automáticamente (no hace falta declarar la factory a mano).
>
> ⚠️ **Mejora sobre el código literal del curso**: `solucion-08` define el handler **sin**
> `addNotRetryableExceptions(...)`, así que un mensaje mal formado se reintenta 3 veces en
> balde antes de la DLT. Añadir esa línea (arriba) lo manda directo a la DLT. La teoría del
> curso (`02-teoria-errores-reintentos.md`) ya lo recomienda.

### Listener: propagar la excepción (no capturarla)
```java
@KafkaListener(topics = "${kafka.topic.orders}",
               groupId = "${spring.kafka.consumer.group-id}")
public void consume(String message, Acknowledgment ack) {
    log.info("Mensaje recibido: {}", message);
    OrderEvent event = objectMapper.readValue(message, OrderEvent.class);
    processOrderEventUseCase.process(event);
    ack.acknowledge();   // solo si OK -> commit del offset
    // Si readValue/process fallan, la excepción PROPAGA: el DefaultErrorHandler
    // reintenta y, agotados los intentos, manda el registro a la DLT.
}
```

> ⚠️ **Anti-patrones (de la teoría del curso)**:
> - `try/catch` que **siempre** hace `ack` → se confirman mensajes fallidos (se pierden).
> - `try/catch` que nunca hace `ack` **sin** error handler → **no** reprocesa de inmediato
>   (solo tras rebalanceo/reinicio); el reproceso fiable lo da el error handler (hace `seek`).
> La forma correcta: dejar propagar y delegar en el `DefaultErrorHandler` (o `@RetryableTopic`).

### Alternativa non-blocking: `@RetryableTopic`
```java
@RetryableTopic(
        attempts = "4",
        backoff = @Backoff(delay = 1000, multiplier = 2.0),
        topicSuffixingStrategy = TopicSuffixingStrategy.SUFFIX_WITH_INDEX_VALUE,
        autoCreateTopics = "false")        // en prod, crea los retry/DLT topics manualmente
@KafkaListener(topics = "${kafka.topic.orders}", groupId = "order-retry-service")
public void listen(String message) {
    processOrderEventUseCase.process(objectMapper.readValue(message, OrderEvent.class));
}

@DltHandler
public void handleDlt(String message) {
    log.error("Mensaje en DLT tras agotar reintentos: {}. Requiere revisión manual.", message);
}
```

| Aspecto | `DefaultErrorHandler` | `@RetryableTopic` |
|---------|----------------------|-------------------|
| Bloquea la partición durante el retry | Sí (blocking) | No (non-blocking) |
| Topics extra | Solo DLT | Retry topics + DLT |
| Ideal para | Reintentos rápidos | Esperas largas (servicio externo caído) |

## Testing — práctica 05

### Test de integración con @EmbeddedKafka
```java
@SpringBootTest(properties = "spring.kafka.bootstrap-servers=${spring.embedded.kafka.brokers}")
@EmbeddedKafka(
        partitions = 1,
        topics = {"orders"},
        brokerProperties = {"auto.create.topics.enable=false"}
)
class OrderKafkaIntegrationTest {

    @Autowired private KafkaTemplate<String, String> kafkaTemplate;
    @Autowired private EmbeddedKafkaBroker embeddedKafka;

    @Test
    void shouldSendMessageToKafkaSuccessfully() throws Exception {
        String json = """
                {"orderId":"ORD-INT-001","product":"Laptop","quantity":1,"totalPrice":999.99,"createdAt":"2024-01-15T10:00:00Z"}
                """;

        kafkaTemplate.send("orders", "ORD-INT-001", json).get(10, TimeUnit.SECONDS);

        Map<String, Object> props = KafkaTestUtils.consumerProps("test-group", "true", embeddedKafka);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");

        Consumer<String, String> consumer = new DefaultKafkaConsumerFactory<>(
                props, new StringDeserializer(), new StringDeserializer()).createConsumer();
        try {
            consumer.subscribe(List.of("orders"));
            ConsumerRecords<String, String> records = KafkaTestUtils.getRecords(consumer, Duration.ofSeconds(10));

            assertFalse(records.isEmpty(), "No se recibieron mensajes del topic orders");
            ConsumerRecord<String, String> record = records.iterator().next();
            assertEquals("ORD-INT-001", record.key());
            assertTrue(record.value().contains("ORD-INT-001"));
        } finally {
            consumer.close();
        }
    }

    @TestConfiguration
    static class KafkaTestProducerConfiguration {
        @Bean
        ProducerFactory<String, String> producerFactory(EmbeddedKafkaBroker broker) {
            Map<String, Object> props = KafkaTestUtils.producerProps(broker);
            props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
            props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
            return new DefaultKafkaProducerFactory<>(props);
        }
        @Bean
        KafkaTemplate<String, String> kafkaTemplate(ProducerFactory<String, String> pf) {
            return new KafkaTemplate<>(pf);
        }
    }
}
```

### Test unitario del publicador con Mockito
```java
@ExtendWith(MockitoExtension.class)
class KafkaOrderPublisherTest {

    @Mock  private KafkaTemplate<String, String> kafkaTemplate;
    @Spy   private ObjectMapper objectMapper = new ObjectMapper();   // tools.jackson.databind
    @InjectMocks private KafkaOrderPublisher publisher;

    @Test
    void shouldUseOrderIdAsKey() {
        ReflectionTestUtils.setField(publisher, "topic", "orders");
        OrderEvent event = new OrderEvent("ORD-123", "Monitor", 1, 499.99, "2024-01-15T10:00:00Z");

        publisher.publish(event);

        verify(kafkaTemplate).send(anyString(), eq("ORD-123"), anyString());
    }

    @Test
    void shouldSerializeEventAsJson() {
        ReflectionTestUtils.setField(publisher, "topic", "orders");
        OrderEvent event = new OrderEvent("ORD-001", "Laptop", 2, 1999.98, "2024-01-15T10:00:00Z");

        publisher.publish(event);

        ArgumentCaptor<String> jsonCaptor = ArgumentCaptor.forClass(String.class);
        verify(kafkaTemplate).send(anyString(), anyString(), jsonCaptor.capture());
        assertTrue(jsonCaptor.getValue().contains("\"orderId\":\"ORD-001\""));
    }
}
```

> **Notas de testing del curso**: `@EmbeddedKafka` con `auto.create.topics.enable=false`
> obliga a declarar los topics en la anotación. El `KafkaTemplate` de test se define en
> una `@TestConfiguration` interna. El test unitario usa `ReflectionTestUtils.setField`
> para inyectar el topic (que viene de `@Value`) y `@Spy` sobre el `ObjectMapper` de Jackson 3.

## Formatos de mensaje: JSON vs Avro — práctica 09

> Teoría del curso: `docs/dia-3/04-teoria-formatos-mensajes.md`. **Recuerda
> [preguntar al usuario JSON vs Avro](#) antes de implementar** (ver aviso al inicio).

| Aspecto | JSON (02/03/06) | Avro + Schema Registry (09) |
|---------|-----------------|------------------------------|
| Sencillez | ✅ Sin infra extra | ❌ Necesita Schema Registry (tercero) + generación de clases |
| ¿Se ve el mensaje? | ✅ Texto plano (kafka-ui/consola/logs) | ❌ Binario (`[0x00][schema-id 4 bytes][binario Avro]`) |
| Schema | Opcional (acoplamiento por convención) | **Obligatorio**, versionado en el Registry |
| Evolución | Manual (puede romper consumidores) | Controlada (BACKWARD/FORWARD/FULL) |
| Tamaño | Grande (repite nombres de campo) | Compacto |
| Tipado | Débil | Fuerte (clases generadas) |

### Infraestructura: Confluent Schema Registry

Avro necesita un **Schema Registry** (servicio aparte). El curso lo levanta con
`infrastructure/schema-registry/docker-compose.yml` (Kafka + `cp-schema-registry` +
`kafka-ui`). El Registry se publica en el host en **`:8085`** (mapeo `8085:8081`),
por eso el `application.yml` usa `schema.registry.url: http://localhost:8085` y **no**
`8081` (ese puerto lo ocupa la app, `server.port: 8081`).

> ⚠️ El módulo de teoría muestra `schema.registry.url: http://localhost:8081` como
> ejemplo genérico; la solución real usa **8085** para no chocar con el puerto de la app.

### Dependencias (pom.xml)

```xml
<properties>
    <java.version>21</java.version>
    <avro.version>1.12.0</avro.version>
    <confluent.version>8.2.0</confluent.version>
</properties>

<!-- Repo de Confluent (kafka-avro-serializer NO está en Maven Central) -->
<repositories>
    <repository>
        <id>confluent</id>
        <url>https://packages.confluent.io/maven/</url>
    </repository>
</repositories>

<dependencies>
    <!-- En Boot 4 el starter de Kafka es spring-boot-starter-kafka -->
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-kafka</artifactId>
    </dependency>
    <dependency>
        <groupId>org.apache.avro</groupId>
        <artifactId>avro</artifactId>
        <version>${avro.version}</version>
    </dependency>
    <dependency>
        <groupId>io.confluent</groupId>
        <artifactId>kafka-avro-serializer</artifactId>
        <version>${confluent.version}</version>
    </dependency>
</dependencies>

<build>
    <plugins>
        <!-- Genera las clases Java a partir de los .avsc en generate-sources -->
        <plugin>
            <groupId>org.apache.avro</groupId>
            <artifactId>avro-maven-plugin</artifactId>
            <version>${avro.version}</version>
            <executions>
                <execution>
                    <phase>generate-sources</phase>
                    <goals><goal>schema</goal></goals>
                    <configuration>
                        <sourceDirectory>${project.basedir}/src/main/avro</sourceDirectory>
                        <outputDirectory>${project.build.directory}/generated-sources/avro</outputDirectory>
                        <stringType>String</stringType>   <!-- campos string -> java.lang.String -->
                    </configuration>
                </execution>
            </executions>
        </plugin>
    </plugins>
</build>
```

### Schema Avro (`src/main/avro/order-created-event.avsc`)

```json
{
  "type": "record",
  "name": "OrderCreatedEvent",
  "namespace": "com.curso.kafka.avro",
  "fields": [
    {"name": "orderId", "type": "string"},
    {"name": "product", "type": "string"},
    {"name": "quantity", "type": "int"},
    {"name": "totalPrice", "type": "double"},
    {"name": "createdAt", "type": "string"}
  ]
}
```

> El `avro-maven-plugin` genera `com.curso.kafka.avro.OrderCreatedEvent` (un
> `SpecificRecord` con builder) en `target/generated-sources/avro`. Para evolución
> compatible (BACKWARD), añade campos nuevos como unión con `null` y `default`:
> `{"name": "discount", "type": ["null","double"], "default": null}`.

### application.yml

```yaml
spring:
  application:
    name: kafka-avro
  kafka:
    bootstrap-servers: localhost:9092
    properties:
      schema.registry.url: http://localhost:8085
    producer:
      key-serializer: org.apache.kafka.common.serialization.StringSerializer
      value-serializer: io.confluent.kafka.serializers.KafkaAvroSerializer
    consumer:
      group-id: avro-consumer-group
      auto-offset-reset: earliest
      key-deserializer: org.apache.kafka.common.serialization.StringDeserializer
      value-deserializer: io.confluent.kafka.serializers.KafkaAvroDeserializer
      properties:
        specific.avro.reader: true     # devuelve OrderCreatedEvent (SpecificRecord), no GenericRecord

kafka:
  topic:
    orders: orders-avro
server:
  port: 8081
```

> Spring Boot **autoconfigura** `KafkaTemplate<String, OrderCreatedEvent>` y el listener
> container factory a partir de estas propiedades: **no hace falta** declarar
> `ProducerFactory` / `ConsumerFactory` a mano (igual que en el resto del curso). El
> serializador/deserializador de Confluent lee `schema.registry.url` de
> `spring.kafka.properties.*` y `specific.avro.reader` de `consumer.properties`.

### Publicador (envía el objeto Avro tipado)

```java
@Component
public class KafkaAvroPublisher implements OrderEventPublisher {

    private final KafkaTemplate<String, OrderCreatedEvent> kafkaTemplate;

    @Value("${kafka.topic.orders}")
    private String topic;

    public KafkaAvroPublisher(KafkaTemplate<String, OrderCreatedEvent> kafkaTemplate) {
        this.kafkaTemplate = kafkaTemplate;
    }

    @Override
    public void publish(OrderEvent event) {
        // Mapea el modelo de dominio al record Avro generado
        OrderCreatedEvent avroEvent = OrderCreatedEvent.newBuilder()
                .setOrderId(event.getOrderId())
                .setProduct(event.getProduct())
                .setQuantity(event.getQuantity())
                .setTotalPrice(event.getTotalPrice())
                .setCreatedAt(event.getCreatedAt())
                .build();

        // key = orderId (misma garantía de orden por pedido que en JSON)
        kafkaTemplate.send(topic, event.getOrderId(), avroEvent);
    }
}
```

### Consumidor (recibe el objeto Avro tipado)

```java
@Component
public class KafkaAvroConsumer {

    private final ProcessOrderEventUseCase processOrderEventUseCase;

    public KafkaAvroConsumer(ProcessOrderEventUseCase processOrderEventUseCase) {
        this.processOrderEventUseCase = processOrderEventUseCase;
    }

    @KafkaListener(topics = "${kafka.topic.orders}", groupId = "${spring.kafka.consumer.group-id}")
    public void consume(OrderCreatedEvent avroEvent) {   // tipo Avro, no String
        OrderEvent event = new OrderEvent(
                avroEvent.getOrderId().toString(),
                avroEvent.getProduct().toString(),
                avroEvent.getQuantity(),
                avroEvent.getTotalPrice(),
                avroEvent.getCreatedAt().toString());
        processOrderEventUseCase.process(event);
    }
}
```

> 📌 **Validación vs. doc oficial + matices**:
> - `KafkaAvroSerializer`/`KafkaAvroDeserializer` + `schema.registry.url` es el patrón
>   estándar de Confluent; correcto. El listener recibe directamente el `SpecificRecord`
>   gracias a `specific.avro.reader=true`.
> - Con `stringType=String` los getters ya devuelven `String`, así que los `.toString()`
>   del consumidor son **redundantes** (inofensivos). Se mantienen porque así está el código
>   del curso; podrías quitarlos.
> - **Auto-registro de schema**: el serializador Confluent registra el schema
>   automáticamente (`auto.register.schemas=true` por defecto). Cómodo en desarrollo, pero
>   en **producción** se suele poner `auto.register.schemas=false` y registrar los schemas
>   por CI/CD, fijando además la compatibilidad (BACKWARD) en el Registry.
> - **No se ve el mensaje**: en el topic viaja binario con un *magic byte* `0x00` + el ID
>   de schema (4 bytes) + el cuerpo Avro. Para inspeccionarlo necesitas kafka-ui conectado
>   al Registry o `kafka-avro-console-consumer`. Esta es justo la contrapartida frente a JSON.

## Observabilidad — práctica 10

> Teoría/práctica del curso: `docs/dia-3/07-practica-observabilidad.md`. **Esta skill la
> activa por defecto** (ver la regla al inicio de *Configuration*). Spring Boot 4 integra
> **Micrometer Observation** de forma nativa con Kafka: con `observation-enabled: true`
> obtienes trazas distribuidas (mismo `traceId` propagado productor→consumidor por las
> cabeceras del mensaje), métricas y health checks **sin código manual**.

### Dependencias (pom.xml)

```xml
<!-- Actuator: endpoints /health, /metrics, /prometheus -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-actuator</artifactId>
</dependency>

<!-- Spring Boot 4: autoconfiguración de tracing -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-micrometer-tracing</artifactId>
</dependency>
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-micrometer-tracing-opentelemetry</artifactId>
</dependency>
<dependency>
    <groupId>io.micrometer</groupId>
    <artifactId>micrometer-tracing-bridge-otel</artifactId>
</dependency>

<!-- Exportador de trazas a consola: ver el traceId en logs sin infraestructura extra -->
<dependency>
    <groupId>io.opentelemetry</groupId>
    <artifactId>opentelemetry-exporter-logging</artifactId>
</dependency>
```

### application.yml (lo que activa la observabilidad)

```yaml
spring:
  kafka:
    listener:
      observation-enabled: true     # trazas automáticas en consumidores
    template:
      observation-enabled: true     # trazas automáticas en productores

management:
  tracing:
    enabled: true
    sampling:
      probability: 1.0              # 100% en desarrollo; baja a 0.1 / 0.01 en producción
  endpoints:
    web:
      exposure:
        include: health,metrics,prometheus
  endpoint:
    health:
      show-details: always

logging:
  pattern:
    console: "%d{HH:mm:ss.SSS} [%thread] [traceId=%mdc{traceId:-}] %-5level %logger{36} - %msg%n"
```

> 📌 **`management.health.kafka.enabled: true`** (opcional): el módulo de teoría lo incluye
> para forzar el indicador `kafka` en `/actuator/health`; la solución 10 lo omite. Añádelo
> si quieres el health del cliente Kafka explícito.

### Activación con factories por código (curso)

Como el curso declara `KafkaTemplate` y el listener factory **por código**, la propiedad
`observation-enabled` **no** la aplica Boot automáticamente: hay que cablearla a mano
(ya incluido en el `KafkaConfiguration` de la práctica 06):

```java
// KafkaTemplate
template.setObservationEnabled(observationEnabled);          // ${spring.kafka.template.observation-enabled}
// ConcurrentKafkaListenerContainerFactory
factory.getContainerProperties().setObservationEnabled(observationEnabled);  // ${spring.kafka.listener.observation-enabled}
```

### Ver el traceId en productor/consumidor

El `traceId` ya aparece en el log gracias a `%mdc{traceId:-}` (no hace falta tocar el
código). Si quieres loggearlo de forma explícita, inyecta el `Tracer` de Micrometer:

```java
private final Tracer tracer;   // io.micrometer.tracing.Tracer

String traceId = tracer.currentSpan() != null
        ? tracer.currentSpan().context().traceId() : "";
log.info("Evento publicado: orderId={}, traceId={}", event.getOrderId(), traceId);
```

> El **mismo `traceId`** sale en el productor y, tras consumir, en el consumidor: Spring lo
> propaga por las cabeceras del mensaje Kafka. Esto sustituye al patrón manual de
> *trackId* (filtro + MDC + headers a mano).

### Endpoints de Actuator

```bash
curl http://localhost:8081/actuator/health | jq          # estado (incluye kafka si está habilitado)
curl http://localhost:8081/actuator/metrics | jq         # lista de métricas
curl http://localhost:8081/actuator/metrics/spring.kafka.template | jq   # latencia/throughput del productor
curl -s http://localhost:8081/actuator/metrics | jq -r '.names[]' | grep '^spring.kafka'
```

### Enviar trazas a un backend (producción)

Para Zipkin/Jaeger/Tempo basta cambiar el exportador y la URL (en vez de
`opentelemetry-exporter-logging`):

```xml
<dependency>
    <groupId>io.zipkin.reporter2</groupId>
    <artifactId>zipkin-reporter-brave</artifactId>
</dependency>
```
```yaml
management:
  zipkin:
    tracing:
      endpoint: http://localhost:9411/api/v2/spans
```

> 📌 **Validación vs. doc oficial + matices**:
> - `observation-enabled` en `listener`/`template` es el mecanismo nativo de Spring Kafka
>   (`ContainerProperties.setObservationEnabled` / `KafkaTemplate.setObservationEnabled`);
>   correcto y suficiente para propagar el contexto de traza por las cabeceras.
> - `sampling.probability: 1.0` es **solo para desarrollo**: en producción muestrea
>   (`0.1`/`0.01`) para no penalizar latencia ni saturar el backend de trazas.
> - El `try/catch` que solo loggea en el consumidor de la solución 10 es un **anti-patrón**
>   de manejo de errores (descarta el mensaje sin reintento/DLT). Para producción, combina
>   la observabilidad con el manejo de errores de la práctica 08 (propagar + `DefaultErrorHandler`/DLT).
> - Inyectar el `Tracer` para loggear el `traceId` es **opcional y didáctico**: con
>   `%mdc{traceId:-}` ya aparece; no añadas esa dependencia al dominio en producción.

## Differences vs Jackson 2 / skill `spring-kafka`

| Tema | Skill `spring-kafka` (Boot 2/3) | Este curso (Boot 4) |
|------|--------------------------------|---------------------|
| ObjectMapper | `com.fasterxml.jackson` | `tools.jackson.databind.ObjectMapper` |
| Serialización (06, base) | `JsonSerializer` a nivel Kafka | `StringSerializer` + JSON manual con el `ObjectMapper` |
| Cabeceras de tipo / seguridad | `spring.json.trusted.packages` | No aplica (se envía `String`, sin cabeceras de tipo) |
| Variante tipada JSON (02/03) | `JsonSerializer`/`JsonDeserializer` | `JacksonJsonSerializer(...).noTypeInfo()` / `JacksonJsonDeserializer` + `setUseTypeHeaders(false)` |
| Serialización binaria (09) | (no cubierto) | Avro + Confluent Schema Registry (`KafkaAvroSerializer`/`KafkaAvroDeserializer`) |
| Java | 17 implícito | 21 |

## Best Practices (curso)

| Do | Don't |
|----|-------|
| Usar la `orderId` como key para preservar orden por pedido | Enviar sin key cuando importa el orden |
| Enviar JSON como `String` (o `noTypeInfo()`/`setUseTypeHeaders(false)` en la variante tipada) | Confiar en cabeceras de tipo entre apps distintas |
| Dejar propagar la excepción del listener para que actúe el manejo de errores | Capturar y solo loggear (se pierde el mensaje, sin DLT) |
| Productor: `acks=all` + `enable.idempotence=true` para durabilidad sin duplicados | `acks=0/1` cuando no puedes perder mensajes |
| `addNotRetryableExceptions(...)` para errores deterministas (deserialización/validación) | Reintentar en balde errores que nunca se resolverán |
| `group-id` distinto por aplicación para fan-out | Reutilizar el mismo group-id sin querer (se reparten) |
| Activar observabilidad por defecto (`observation-enabled: true` + Actuator) | Implementar trazabilidad manual con filtros/MDC/headers a mano |
| Bajar `sampling.probability` (0.1/0.01) en producción | Dejar `1.0` en producción (penaliza latencia y satura el backend) |
| Externalizar credenciales SASL en producción | `password` en el `application.yml` versionado |
| `@EmbeddedKafka` para integración, Mockito para unidad | Levantar un broker real en tests unitarios |

## Cobertura

Esta skill cubre **todo el curso**: base + seguridad (04) + tests (05) +
particiones (06) + errores productor (07) + errores consumidor (08) +
formatos JSON/Avro (09) + observabilidad (10).

## Reference Documentation
- [Spring Kafka Reference](https://docs.spring.io/spring-kafka/reference/)
- [Spring Boot Kafka Docs](https://docs.spring.io/spring-boot/reference/messaging/kafka.html)
- [Confluent Schema Registry / Avro Serializer](https://docs.confluent.io/platform/current/schema-registry/index.html)
- [Apache Avro Specification](https://avro.apache.org/docs/)
- [Spring Kafka — Micrometer Observation](https://docs.spring.io/spring-kafka/reference/kafka/micrometer.html)
- [Spring Boot — Observability / Tracing](https://docs.spring.io/spring-boot/reference/actuator/tracing.html)
- Teoría del curso: `docs/*`
