package es.ugarrio.arqui.notification.channels.web;

import es.ugarrio.arqui.notification.domain.model.Notification;
import es.ugarrio.arqui.notification.domain.model.NotificationChannel;
import es.ugarrio.arqui.notification.domain.model.NotificationContent;
import es.ugarrio.arqui.notification.domain.model.NotificationId;
import es.ugarrio.arqui.notification.domain.model.NotificationPriority;
import es.ugarrio.arqui.notification.domain.model.NotificationStatus;
import es.ugarrio.arqui.notification.domain.model.RecipientContact;
import es.ugarrio.arqui.notification.domain.model.UserId;
import es.ugarrio.arqui.notification.output.SseConnection;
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
 * Tests del registro LOCAL de conexiones SSE (fase 5, sse-multipod-fanout §7-§8).
 *
 * Usa SseEmitter reales envueltos en SseConnection: un emitter recien creado (sin
 * response asociada) bufferiza los send() sin fallar, lo que permite probar la
 * entrega "viva" sin servlet container. Las conexiones muertas se simulan con una
 * subclase cuyo send() lanza IOException.
 */
class LocalSseConnectionRegistryTest {

    private LocalSseConnectionRegistry registry;

    @BeforeEach
    void setUp() {
        registry = new LocalSseConnectionRegistry();
    }

    @Test
    @DisplayName("deliver sin conexion registrada devuelve false (este pod no tiene al usuario)")
    void deliverSinEmitterDevuelveFalse() {
        assertThat(registry.deliver("user-1", "id-1", "{}")).isFalse();
    }

    @Test
    @DisplayName("deliver con conexion viva envia el evento y devuelve true")
    void deliverConEmitterVivoDevuelveTrue() {
        registry.register("user-1", connection(new SseEmitter()));

        assertThat(registry.deliver("user-1", "id-1", "{\"k\":\"v\"}")).isTrue();
    }

    @Test
    @DisplayName("deliver a conexion muerta devuelve false y retira la conexion del registro")
    void deliverAConexionMuertaDevuelveFalseYRetiraElEmitter() {
        FailingSseEmitter dead = new FailingSseEmitter();
        registry.register("user-1", connection(dead));

        assertThat(registry.deliver("user-1", "id-1", "{}")).isFalse();
        assertThat(dead.sendAttempts).isEqualTo(1);

        // Segundo intento: la conexion ya no esta en el mapa, ni siquiera se intenta el send
        assertThat(registry.deliver("user-1", "id-2", "{}")).isFalse();
        assertThat(dead.sendAttempts).isEqualTo(1);
    }

    @Test
    @DisplayName("deliver a una conexion ya completada devuelve false y la retira (no propaga IllegalStateException)")
    void deliverAEmitterCompletadoDevuelveFalseYLoRetira() {
        SseEmitter emitter = new SseEmitter();
        registry.register("user-1", connection(emitter));
        emitter.complete(); // p. ej. el cliente cerro la pestana antes del onCompletion

        assertThat(registry.deliver("user-1", "id-1", "{}")).isFalse();
        assertThat(registry.deliver("user-1", "id-2", "{}")).isFalse();
    }

    @Test
    @DisplayName("registrar una segunda conexion para el mismo usuario completa la anterior")
    void registrarSegundoEmitterCompletaElAnterior() {
        TrackingSseEmitter first = new TrackingSseEmitter();
        SseEmitter second = new SseEmitter();

        registry.register("user-1", connection(first));
        registry.register("user-1", connection(second));

        assertThat(first.completed).isTrue();
        // El activo es el segundo: la entrega sigue funcionando
        assertThat(registry.deliver("user-1", "id-1", "{}")).isTrue();
    }

    @Test
    @DisplayName("remove elimina la conexion del registro cuando es la activa")
    void removeEmitterEliminaDelRegistro() {
        SseEmitter emitter = new SseEmitter();
        SseConnection connection = connection(emitter);
        registry.register("user-1", connection);
        registry.remove("user-1", connection);

        assertThat(registry.deliver("user-1", "id-1", "{}")).isFalse();
    }

    @Test
    @DisplayName("el callback tardio de la conexion reemplazada NO borra la conexion nueva (carrera de reconexion)")
    void callbackTardioDelEmitterReemplazadoNoBorraElNuevo() {
        TrackingSseEmitter first = new TrackingSseEmitter();
        SseConnection firstConnection = connection(first);
        SseEmitter second = new SseEmitter();
        registry.register("user-1", firstConnection);
        registry.register("user-1", connection(second)); // reemplazo: dispara complete() de first

        // onCompletion tardio de la conexion VIEJA: pide retirarse a si misma
        registry.remove("user-1", firstConnection);

        // La conexion nueva sigue viva y entregando
        assertThat(registry.deliver("user-1", "id-1", "{}")).isTrue();
    }

    @Test
    @DisplayName("el heartbeat retira las conexiones muertas y conserva las vivas")
    void heartbeatEliminaEmittersMuertos() {
        FailingSseEmitter dead = new FailingSseEmitter();
        registry.register("user-dead", connection(dead));
        registry.register("user-alive", connection(new SseEmitter()));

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
        registry.register("user-1", connection(new SseEmitter()));
        List<Notification> pending = List.of(webSentNotification(), webSentNotification());

        assertThat(registry.catchUp("user-1", pending)).isEqualTo(2);
    }

    @Test
    @DisplayName("catchUp se interrumpe al morir la conexion: devuelve las entregadas y no insiste con el resto")
    void catchUpSeInterrumpeSiLaConexionMuere() {
        FailingSseEmitter dead = new FailingSseEmitter();
        registry.register("user-1", connection(dead));
        List<Notification> pending = List.of(
                webSentNotification(), webSentNotification(), webSentNotification());

        assertThat(registry.catchUp("user-1", pending)).isZero();
        // Un unico intento fisico: al primer fallo la conexion se retira del
        // registro y el resto ni se intenta (queda para el proximo catch-up)
        assertThat(dead.sendAttempts).isEqualTo(1);
    }

    @Test
    @DisplayName("catchUp sin conexion registrada no entrega nada")
    void catchUpSinEmitterNoEntregaNada() {
        assertThat(registry.catchUp("user-1", List.of(webSentNotification()))).isZero();
    }

    private static SseConnection connection(SseEmitter emitter) {
        return new SseConnection(emitter);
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
