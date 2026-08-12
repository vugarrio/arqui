package es.ugarrio.arqui.notification.messaging.consumer;

import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.common.TopicPartition;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

/**
 * Gestion de errores del consumer de arqui.order.events (design-fase3): tras reintentos
 * con backoff, el registro venenoso (schemaVersion desconocida, payload malformado) o el
 * fallo persistente (user-ms/SMTP caidos mas alla del backoff) van a la DLQ
 * {@code arqui.notification.dlq.order-events}. Reprocesar la DLQ reenvia el email.
 *
 * Mismo patron que order-ms (DefaultErrorHandler + DeadLetterPublishingRecoverer, DLQ
 * unica del consumidor sin sufijo por particion). Backoff mas generoso que el de order-ms:
 * aqui los fallos tipicos son transitorios (user-ms reiniciando, SMTP lento), no venenosos.
 */
@Slf4j
@Configuration
public class KafkaConsumerConfig {

    @Bean
    public DefaultErrorHandler orderEventsErrorHandler(
            KafkaTemplate<Object, Object> kafkaTemplate,
            @Value("${notification.order-events.dlq:arqui.notification.dlq.order-events}") String dlqTopic) {

        var recoverer = new DeadLetterPublishingRecoverer(kafkaTemplate,
                (record, exception) -> {
                    log.error("Evento de pedido a DLQ '{}' (offset {}): {}",
                            dlqTopic, record.offset(), exception.getMessage());
                    return new TopicPartition(dlqTopic, record.partition());
                });

        // 5 reintentos x 2s: user-ms o mailpit reiniciando se recuperan solos.
        var errorHandler = new DefaultErrorHandler(recoverer, new FixedBackOff(2000L, 5L));
        // Version/payload invalidos NO se recuperan reintentando: a la DLQ directamente
        // (cubre los dos parsers del consumer: OrderPaid y OrderShipped/OrderDelivered).
        errorHandler.addNotRetryableExceptions(
                OrderPaidEnvelope.UnsupportedEventException.class,
                OrderStatusEnvelope.UnsupportedEventException.class,
                IllegalArgumentException.class);
        return errorHandler;
    }
}
