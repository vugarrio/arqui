package com.arqui.order.infrastructure.messaging.consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Gestión de errores del consumidor de arqui.product.events (diseño §4.5): tras unos pocos
 * reintentos escalonados, el registro venenoso (schemaVersion desconocida, payload
 * malformado, o fallo repetido del caso de uso) se enruta a la DLQ
 * {@code arqui.order.dlq.product-events} — la réplica del resto del catálogo sigue viva.
 *
 * DefaultErrorHandler + DeadLetterPublishingRecoverer es el patrón Spring estándar. El
 * KafkaTemplate<Object,Object> lo autoconfigura Boot; aquí solo se cablea el error handler
 * al DLT con nombre de tópico fijo (sin sufijo por partición: una DLQ única del consumidor).
 */
@Configuration
public class KafkaConsumerConfig {

    private static final Logger log = LoggerFactory.getLogger(KafkaConsumerConfig.class);

    @Bean
    public DefaultErrorHandler productEventsErrorHandler(
            KafkaTemplate<Object, Object> kafkaTemplate,
            @Value("${order.consumer.product-events.dlq:arqui.order.dlq.product-events}") String dlqTopic) {

        var recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate,
                (record, exception) -> {
                    log.error("Evento de producto a DLQ '{}' (offset {}): {}",
                            dlqTopic, record.offset(), exception.getMessage());
                    return new org.apache.kafka.common.TopicPartition(dlqTopic, record.partition());
                });

        // Un evento con versión/payload inválido NO se recupera reintentando: a la DLQ ya.
        var errorHandler = new DefaultErrorHandler(recoverer, new FixedBackOff(500L, 2L));
        errorHandler.addNotRetryableExceptions(
                ProductEventEnvelope.UnsupportedEventException.class,
                IllegalArgumentException.class);
        return errorHandler;
    }
}
