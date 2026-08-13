package es.ugarrio.arqui.product.infrastructure.messaging.outbox;

import es.ugarrio.arqui.product.domain.event.PriceChanged;
import es.ugarrio.arqui.product.domain.event.ProductDiscontinued;
import es.ugarrio.arqui.product.domain.model.Money;
import es.ugarrio.arqui.product.domain.model.ProductId;
import es.ugarrio.arqui.product.domain.model.Sku;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import io.opentelemetry.api.trace.Span;
import io.opentelemetry.context.Scope;
import io.opentelemetry.sdk.OpenTelemetrySdk;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.export.SimpleSpanProcessor;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integración del relay contra Kafka real (Testcontainers): lee lo pendiente en orden,
 * publica en arqui.product.events con key = productId, envelope versionado, y marca
 * published_at tras el ack. Cableado a mano (sin contexto Spring): las piezas son
 * explícitas y el test no arrastra la config del micro.
 */
@Testcontainers(disabledWithoutDocker = true)
class ProductOutboxRelayIntegrationTest {

    private static final String TOPIC = "arqui.product.events";

    @Container
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine")
            .waitingFor(Wait.forListeningPort())
            // No hay contexto Spring en este IT: el esquema no puede venir de Liquibase
            .withInitScript("db/outbox-schema-test.sql");

    // 4.0.0 y no 3.9.0 (la del compose): el wrapper docker de 3.9 valida advertised.listeners
    // en el format ANTES de que Testcontainers 2.x pueda parchearlos vía starter script.
    @Container
    static KafkaContainer kafka = new KafkaContainer("apache/kafka:4.0.0");

    @Test
    void relayPublishesPendingEventsInOrderAndMarksThemAfterAck() {
        var jdbcClient = JdbcClient.create(dataSource());
        var publisher = new OutboxProductEventPublisher(jdbcClient);

        // SDK de OTel real en memoria: permite comprobar el Span Link que el relay añade,
        // no solo que el mensaje llegue a Kafka (docs/observability.md §Outbox y trazas).
        var spanExporter = InMemorySpanExporter.create();
        var openTelemetry = OpenTelemetrySdk.builder()
                .setTracerProvider(SdkTracerProvider.builder()
                        .addSpanProcessor(SimpleSpanProcessor.create(spanExporter))
                        .build())
                .build();
        var relay = new ProductOutboxRelay(jdbcClient, kafkaTemplate(), openTelemetry, TOPIC, 50);

        // Dos eventos del MISMO agregado: el orden por producto es la garantía a validar
        var productId = ProductId.newId();
        var sku = Sku.of("RELAY-001");
        var priceChanged = new PriceChanged(productId, sku,
                Money.of(new BigDecimal("89.99"), "EUR"), Money.of(new BigDecimal("79.99"), "EUR"),
                "Rebajas", Instant.parse("2026-07-06T10:00:00Z"));
        var discontinued = new ProductDiscontinued(productId, sku, "Fin de vida",
                Instant.parse("2026-07-06T11:00:00Z"));

        // Simula el span de la petición HTTP que escribió los eventos: el publisher captura
        // el contexto ACTIVO (Context.current(), independiente de qué SDK lo abrió), así que
        // basta con hacerlo current antes de llamar a publish().
        Span requestSpan = openTelemetry.getTracer("it").spanBuilder("PUT /api/products/{id}/price").startSpan();
        try (Scope ignored = requestSpan.makeCurrent()) {
            publisher.publish(List.of(priceChanged, discontinued));
        } finally {
            requestSpan.end();
        }

        relay.relayPending();

        // El span "outbox publish PriceChanged" del relay debe enlazar al span de la petición,
        // no colgar de él como padre (un lote publica eventos de peticiones distintas).
        var publishSpans = spanExporter.getFinishedSpanItems().stream()
                .filter(s -> s.getName().startsWith("outbox publish"))
                .toList();
        assertThat(publishSpans).hasSize(2);
        assertThat(publishSpans).allSatisfy(span -> {
            assertThat(span.getParentSpanId()).isNotEqualTo(requestSpan.getSpanContext().getSpanId());
            assertThat(span.getLinks()).hasSize(1);
            var link = span.getLinks().get(0);
            assertThat(link.getSpanContext().getTraceId()).isEqualTo(requestSpan.getSpanContext().getTraceId());
            assertThat(link.getSpanContext().getSpanId()).isEqualTo(requestSpan.getSpanContext().getSpanId());
        });

        // 1) Consumidor real: ambos mensajes, en orden, con key = productId
        try (var consumer = consumer()) {
            consumer.subscribe(List.of(TOPIC));
            var records = new java.util.ArrayList<org.apache.kafka.clients.consumer.ConsumerRecord<String, String>>();
            var deadline = System.currentTimeMillis() + 15_000;
            while (records.size() < 2 && System.currentTimeMillis() < deadline) {
                consumer.poll(Duration.ofMillis(500)).forEach(records::add);
            }
            assertThat(records).hasSize(2);
            assertThat(records).allSatisfy(r -> assertThat(r.key()).isEqualTo(productId.value().toString()));

            var mapper = JsonMapper.builder().build();
            var first = mapper.readTree(records.get(0).value());
            var second = mapper.readTree(records.get(1).value());
            assertThat(first.get("eventType").asString()).isEqualTo("PriceChanged");
            assertThat(second.get("eventType").asString()).isEqualTo("ProductDiscontinued");
            assertThat(first.get("schemaVersion").asInt()).isEqualTo(1);
            assertThat(first.get("aggregateId").asString()).isEqualTo(productId.value().toString());
            assertThat(first.get("occurredOn").asString()).isEqualTo("2026-07-06T10:00:00Z");
            assertThat(first.get("payload").get("newPrice").get("amount").decimalValue())
                    .isEqualByComparingTo("79.99");
        }

        // 2) Marcado tras el ack: nada queda pendiente
        Long pending = jdbcClient.sql("SELECT count(*) FROM outbox WHERE published_at IS NULL")
                .query(Long.class)
                .single();
        assertThat(pending).isZero();
    }

    // ------------------------------------------------------------------ cableado

    private static PGSimpleDataSource dataSource() {
        var ds = new PGSimpleDataSource();
        ds.setUrl(postgres.getJdbcUrl());
        ds.setUser(postgres.getUsername());
        ds.setPassword(postgres.getPassword());
        return ds;
    }

    private static KafkaTemplate<String, String> kafkaTemplate() {
        Map<String, Object> props = new HashMap<>();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers());
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.ACKS_CONFIG, "all");
        props.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        return new KafkaTemplate<>(new DefaultKafkaProducerFactory<>(props));
    }

    private static KafkaConsumer<String, String> consumer() {
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers());
        props.put(ConsumerConfig.GROUP_ID_CONFIG, "outbox-relay-it");
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        return new KafkaConsumer<>(props);
    }
}
