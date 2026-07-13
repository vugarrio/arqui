package com.arqui.billing.infrastructure.messaging.consumer;

import com.arqui.billing.domain.exception.InvalidInvoiceDataException;
import org.apache.kafka.common.TopicPartition;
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
 * Gestión de errores del consumer de arqui.order.events: tras reintentos con backoff,
 * el registro venenoso (schemaVersion desconocida, payload malformado o que viola la
 * forma de los VOs) o el fallo persistente (BD caída más allá del backoff) van a la DLQ
 * {@code arqui.billing.dlq.order-events}. Reprocesar la DLQ reintenta la emisión: el
 * dedupe por eventId (I-7) garantiza que nunca duplica factura.
 *
 * Mismo patrón que notification-ms (DefaultErrorHandler + DeadLetterPublishingRecoverer,
 * DLQ única del consumidor sin sufijo por partición).
 */
@Configuration
public class KafkaConsumerConfig {

    private static final Logger log = LoggerFactory.getLogger(KafkaConsumerConfig.class);

    @Bean
    public DefaultErrorHandler orderEventsErrorHandler(
            KafkaTemplate<Object, Object> kafkaTemplate,
            @Value("${billing.order-events.dlq:arqui.billing.dlq.order-events}") String dlqTopic) {

        var recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate,
                (record, exception) -> {
                    log.error("Evento de pedido a DLQ '{}' (offset {}): {}",
                            dlqTopic, record.offset(), exception.getMessage());
                    return new TopicPartition(dlqTopic, record.partition());
                });

        // 5 reintentos x 2s: postgres o kafka reiniciando se recuperan solos.
        var errorHandler = new DefaultErrorHandler(recoverer, new FixedBackOff(2000L, 5L));
        // Versión/payload inválidos NO se recuperan reintentando: a la DLQ directamente.
        errorHandler.addNotRetryableExceptions(
                OrderPaidEnvelope.UnsupportedEventException.class,
                InvalidInvoiceDataException.class,
                IllegalArgumentException.class);
        return errorHandler;
    }
}
