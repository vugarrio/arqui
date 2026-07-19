package com.empresa.notification.channels.web;

import com.empresa.notification.domain.model.Notification;
import com.empresa.notification.domain.model.NotificationChannel;
import com.empresa.notification.domain.model.NotificationContent;
import com.empresa.notification.domain.model.NotificationId;
import com.empresa.notification.domain.model.NotificationPriority;
import com.empresa.notification.domain.model.NotificationStatus;
import com.empresa.notification.domain.model.RecipientContact;
import com.empresa.notification.domain.model.UserId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests del registro LOCAL de emitters SSE (fase 5, sse-multipod-fanout §7-§8).
 *
 * Usa SseEmitter reales: un emitter recien creado (sin response asociada) bufferiza
 * los send() sin fallar, lo que permite probar la entrega "viva" sin servlet container.
 * Las conexiones muertas se simulan con una subclase cuyo send() lanza IOException.
 */
class LocalSseEmitterRegistryTest {

    private LocalSseEmitterRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new LocalSseEmitterRegistry();
    }

    @Test
    @DisplayName("deliver sin emitter registrado devuelve false (este pod no tiene al usuario)")
    void deliverSinEmitterDevuelveFalse() {
        assertThat(registry.deliver("user-1", "id-1", "{}")).isFalse();
    }

    @Test
    @DisplayName("deliver con emitter vivo envia el evento y devuelve true")
    void deliverConEmitterVivoDevuelveTrue() {
        registry.registerEmitter("user-1", new SseEmitter());

        assertThat(registry.deliver("user-1", "id-1", "{\"k\":\"v\"}")).isTrue();
    }

    @Test
    @DisplayName("deliver a conexion muerta devuelve false y retira el emitter del registro")
    void deliverAConexionMuertaDevuelveFalseYRetiraElEmitter() {
        FailingSseEmitter dead = new FailingSseEmitter();
        registry.registerEmitter("user-1", dead);

        assertThat(registry.deliver("user-1", "id-1", "{}")).isFalse();
        assertThat(dead.sendAttempts).isEqualTo(1);

        // Segundo intento: el emitter ya no esta en el mapa, ni siquiera se intenta el send
        assertThat(registry.deliver("user-1", "id-2", "{}")).isFalse();
        assertThat(dead.sendAttempts).isEqualTo(1);
    }

    @Test
    @DisplayName("deliver a un emitter ya completado devuelve false y lo retira (no propaga IllegalStateException)")
    void deliverAEmitterCompletadoDevuelveFalseYLoRetira() {
        SseEmitter emitter = new SseEmitter();
        registry.registerEmitter("user-1", emitter);
        emitter.complete(); // p. ej. el cliente cerro la pestana antes del onCompletion

        assertThat(registry.deliver("user-1", "id-1", "{}")).isFalse();
        assertThat(registry.deliver("user-1", "id-2", "{}")).isFalse();
    }

    @Test
    @DisplayName("registrar un segundo emitter para el mismo usuario completa el anterior")
    void registrarSegundoEmitterCompletaElAnterior() {
        TrackingSseEmitter first = new TrackingSseEmitter();
        SseEmitter second = new SseEmitter();

        registry.registerEmitter("user-1", first);
        registry.registerEmitter("user-1", second);

        assertThat(first.completed).isTrue();
        // El activo es el segundo: la entrega sigue funcionando
        assertThat(registry.deliver("user-1", "id-1", "{}")).isTrue();
    }

    @Test
    @DisplayName("removeEmitter elimina la conexion del registro cuando el emitter es el activo")
    void removeEmitterEliminaDelRegistro() {
        SseEmitter emitter = new SseEmitter();
        registry.registerEmitter("user-1", emitter);
        registry.removeEmitter("user-1", emitter);

        assertThat(registry.deliver("user-1", "id-1", "{}")).isFalse();
    }

    @Test
    @DisplayName("el callback tardio del emitter reemplazado NO borra al emitter nuevo (carrera de reconexion)")
    void callbackTardioDelEmitterReemplazadoNoBorraElNuevo() {
        TrackingSseEmitter first = new TrackingSseEmitter();
        SseEmitter second = new SseEmitter();
        registry.registerEmitter("user-1", first);
        registry.registerEmitter("user-1", second); // reemplazo: dispara complete() de first

        // onCompletion tardio del emitter VIEJO: pide retirarse a si mismo
        registry.removeEmitter("user-1", first);

        // La conexion nueva sigue viva y entregando
        assertThat(registry.deliver("user-1", "id-1", "{}")).isTrue();
    }

    @Test
    @DisplayName("el heartbeat retira los emitters muertos y conserva los vivos")
    void heartbeatEliminaEmittersMuertos() {
        FailingSseEmitter dead = new FailingSseEmitter();
        registry.registerEmitter("user-dead", dead);
        registry.registerEmitter("user-alive", new SseEmitter());

        registry.heartbeat();

        // El muerto desaparecio: deliver ya no intenta enviar por el
        assertThat(registry.deliver("user-dead", "id-1", "{}")).isFalse();
        assertThat(dead.sendAttempts).isEqualTo(1);
        // ... y su request quedo liberada via completeWithError
        assertThat(dead.completedWithError).isTrue();
        // El vivo sobrevive al heartbeat
        assertThat(registry.deliver("user-alive", "id-2", "{}")).isTrue();
    }

    @Test
    @DisplayName("catchUp con conexion viva entrega todas las pendientes y devuelve cuantas")
    void catchUpEntregaTodasLasPendientes() {
        registry.registerEmitter("user-1", new SseEmitter());
        List<Notification> pending = List.of(webSentNotification(), webSentNotification());

        assertThat(registry.catchUp("user-1", pending)).isEqualTo(2);
    }

    @Test
    @DisplayName("catchUp se interrumpe al morir la conexion: devuelve las entregadas y no insiste con el resto")
    void catchUpSeInterrumpeSiLaConexionMuere() {
        FailingSseEmitter dead = new FailingSseEmitter();
        registry.registerEmitter("user-1", dead);
        List<Notification> pending = List.of(
                webSentNotification(), webSentNotification(), webSentNotification());

        assertThat(registry.catchUp("user-1", pending)).isZero();
        // Un unico intento fisico: al primer fallo el emitter se retira del
        // registro y el resto ni se intenta (queda para el proximo catch-up)
        assertThat(dead.sendAttempts).isEqualTo(1);
    }

    @Test
    @DisplayName("catchUp sin emitter registrado no entrega nada")
    void catchUpSinEmitterNoEntregaNada() {
        assertThat(registry.catchUp("user-1", List.of(webSentNotification()))).isZero();
    }

    private Notification webSentNotification() {
        UUID userId = UUID.randomUUID();
        return new Notification(
                NotificationId.of(UUID.randomUUID()),
                UserId.of(userId),
                new NotificationChannel.Web(userId.toString()),
                new NotificationStatus.Sent(Instant.now()),
                NotificationPriority.NORMAL,
                NotificationContent.of("Pedido enviado", "cuerpo"),
                RecipientContact.of(userId.toString()),
                Instant.now(),
                Instant.now(),
                null);
    }

    /** Simula una conexion TCP muerta: todo send() lanza IOException. */
    private static final class FailingSseEmitter extends SseEmitter {
        private int sendAttempts;
        private boolean completedWithError;

        @Override
        public void send(SseEventBuilder builder) throws IOException {
            sendAttempts++;
            throw new IOException("conexion rota (simulada en test)");
        }

        @Override
        public void completeWithError(Throwable ex) {
            completedWithError = true;
        }
    }

    /** Registra si complete() fue invocado, sin tocar el ciclo de vida real. */
    private static final class TrackingSseEmitter extends SseEmitter {
        private boolean completed;

        @Override
        public void complete() {
            completed = true;
        }
    }
}
