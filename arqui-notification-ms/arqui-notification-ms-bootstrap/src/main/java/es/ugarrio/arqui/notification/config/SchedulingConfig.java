package es.ugarrio.arqui.notification.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Habilita las tareas @Scheduled del micro.
 *
 * Hoy la unica es el heartbeat SSE de LocalSseConnectionRegistry (fase 5,
 * sse-multipod-fanout §8): sin @EnableScheduling el keep-alive no corre y los
 * LB/ingress cortarian las conexiones SSE ociosas.
 */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
