package es.ugarrio.arqui.notification.channels.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;

/**
 * SUBSCRIBE del fanout multi-pod (fase 5, sse-multipod-fanout §5): registra el
 * listener sobre el canal de notificaciones web. Solo existe con
 * notification.web.fanout=redis — con fanout local no hay contenedor ni suscripcion.
 */
@Configuration
@ConditionalOnProperty(name = "notification.web.fanout", havingValue = "redis")
public class RedisFanoutConfig {

    @Bean
    RedisMessageListenerContainer redisMessageListenerContainer(
            RedisConnectionFactory connectionFactory,
            RedisWebNotificationListener listener,
            @Value("${notification.web.redis-channel:web-notifications}") String channel) {
        var container = new RedisMessageListenerContainer();
        container.setConnectionFactory(connectionFactory);
        container.addMessageListener(listener, new ChannelTopic(channel));
        return container;
    }
}
