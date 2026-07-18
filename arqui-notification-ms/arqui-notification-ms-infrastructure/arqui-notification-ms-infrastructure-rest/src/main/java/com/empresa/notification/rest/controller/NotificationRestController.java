package com.empresa.notification.rest.controller;

import com.empresa.notification.domain.model.Notification;
import com.empresa.notification.domain.model.NotificationId;
import com.empresa.notification.output.SseEmitterRegistryPort;
import com.empresa.notification.rest.api.NotificationsApi;
import com.empresa.notification.rest.mapper.NotificationRestMapper;
import com.empresa.notification.rest.model.BulkNotificationRequest;
import com.empresa.notification.rest.model.BulkNotificationResponse;
import com.empresa.notification.rest.model.NotificationPageResponse;
import com.empresa.notification.rest.model.NotificationResponse;
import com.empresa.notification.rest.model.SendNotificationRequest;
import com.empresa.notification.usecase.GetNotificationUseCase;
import com.empresa.notification.usecase.ListNotificationsQuery;
import com.empresa.notification.usecase.ListNotificationsUseCase;
import com.empresa.notification.usecase.MarkNotificationAsReadUseCase;
import com.empresa.notification.usecase.NotificationPage;
import com.empresa.notification.usecase.SendBulkNotificationUseCase;
import com.empresa.notification.usecase.SendNotificationCommand;
import com.empresa.notification.usecase.SendNotificationUseCase;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.UUID;

/**
 * Adaptador REST de entrada. Implementa la interfaz generada por OpenAPI Generator.
 * NUNCA modifica la interfaz generada: el contrato es el YAML.
 *
 * El metodo streamNotifications() abre la conexion SSE del usuario y registra el
 * emitter en el SseEmitterRegistryPort (implementado por LocalSseEmitterRegistry
 * en infra-channels) y hace catch-up: empuja las notificaciones WEB no leidas
 * (status SENT) por el emitter recien abierto via SseEmitterRegistryPort.catchUp
 * — entrega LOCAL directa, nunca a traves del fanout entre pods
 * (sse-multipod-fanout §6). El stream no tiene timeout de servidor (SSE_TIMEOUT_MS = 0):
 * las conexiones muertas las retira el heartbeat del registro y el cliente
 * EventSource reconecta solo (fase 5, sse-multipod-fanout §8).
 */
@Slf4j
@RestController
@RequiredArgsConstructor
public class NotificationRestController implements NotificationsApi {

    /** 0 = sin timeout de servidor: la vida de la conexion la gobierna el heartbeat. */
    private static final long SSE_TIMEOUT_MS = 0L;

    /**
     * Tope del catch-up al abrir el stream: como mucho UNA pagina con las N no
     * leidas MAS RECIENTES (la query ordena created_at DESC); si hay mas, el
     * resto sigue accesible por el GET /notifications paginado. El inicializador
     * cubre la instanciacion directa en tests unitarios; Spring lo sobreescribe
     * con la property (coherente con notification.web.heartbeat-ms).
     */
    @Value("${notification.web.catchup-size:50}")
    private int catchupSize = 50;

    private final SendNotificationUseCase sendNotificationUseCase;
    private final SendBulkNotificationUseCase sendBulkNotificationUseCase;
    private final GetNotificationUseCase getNotificationUseCase;
    private final ListNotificationsUseCase listNotificationsUseCase;
    private final MarkNotificationAsReadUseCase markNotificationAsReadUseCase;
    private final NotificationRestMapper mapper;
    private final SseEmitterRegistryPort sseEmitterRegistry;

    @Override
    public ResponseEntity<NotificationResponse> sendNotification(SendNotificationRequest sendNotificationRequest) {
        log.info("POST /notifications - userId={}, channel={}",
                sendNotificationRequest.getUserId(), sendNotificationRequest.getChannel());
        SendNotificationCommand command = mapper.toCommand(sendNotificationRequest);
        Notification notification = sendNotificationUseCase.send(command);
        return ResponseEntity.status(201).body(mapper.toResponse(notification));
    }

    @Override
    public ResponseEntity<BulkNotificationResponse> sendBulkNotifications(BulkNotificationRequest bulkNotificationRequest) {
        log.info("POST /notifications/bulk - cantidad={}", bulkNotificationRequest.getNotifications().size());

        List<SendNotificationCommand> commands = bulkNotificationRequest.getNotifications().stream()
                .map(mapper::toCommand)
                .toList();

        List<Notification> results = sendBulkNotificationUseCase.sendBulk(commands);

        long sent = results.stream()
                .filter(n -> "SENT".equals(n.getStatus().statusType()))
                .count();
        long failed = results.size() - sent;

        BulkNotificationResponse response = new BulkNotificationResponse();
        response.setSent((int) sent);
        response.setFailed((int) failed);
        response.setNotifications(results.stream().map(mapper::toResponse).toList());

        return ResponseEntity.status(201).body(response);
    }

    @Override
    public ResponseEntity<NotificationResponse> getNotification(UUID id) {
        log.debug("GET /notifications/{}", id);
        return getNotificationUseCase.findById(NotificationId.of(id))
                .map(mapper::toResponse)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @Override
    public ResponseEntity<NotificationPageResponse> listNotifications(
            UUID userId, String channel, String status, Integer page, Integer size) {

        log.debug("GET /notifications - userId={}, channel={}, status={}, page={}, size={}",
                userId, channel, status, page, size);

        int effectivePage = page != null ? page : 0;
        int effectiveSize = size != null ? size : 20;

        ListNotificationsQuery query = new ListNotificationsQuery(
                userId, channel, status, effectivePage, effectiveSize);

        NotificationPage notificationPage = listNotificationsUseCase.list(query);

        NotificationPageResponse response = new NotificationPageResponse();
        response.setContent(notificationPage.content().stream().map(mapper::toResponse).toList());
        response.setPage(notificationPage.page());
        response.setSize(notificationPage.size());
        response.setTotalElements(notificationPage.totalElements());
        response.setTotalPages(notificationPage.totalPages());

        return ResponseEntity.ok(response);
    }

    @Override
    public ResponseEntity<NotificationResponse> markNotificationAsRead(UUID id) {
        log.info("PATCH /notifications/{}/read", id);
        Notification notification = markNotificationAsReadUseCase.markAsRead(NotificationId.of(id));
        return ResponseEntity.ok(mapper.toResponse(notification));
    }

    @Override
    @SuppressWarnings("unchecked")
    public ResponseEntity<String> streamNotifications(UUID xUserId) {
        log.info("Nueva conexion SSE registrada para userId={}", xUserId);
        String userId = xUserId.toString();

        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        sseEmitterRegistry.registerEmitter(userId, emitter);

        // Cada callback pasa SU emitter: la retirada es condicional por identidad,
        // asi el onCompletion tardio de un emitter reemplazado no borra al nuevo.
        emitter.onCompletion(() -> {
            log.info("Conexion SSE completada para userId={}", userId);
            sseEmitterRegistry.removeEmitter(userId, emitter);
        });
        // Con SSE_TIMEOUT_MS = 0 este callback nunca dispara (codigo muerto deliberado).
        emitter.onTimeout(() -> {
            log.info("Timeout SSE para userId={}", userId);
            sseEmitterRegistry.removeEmitter(userId, emitter);
            emitter.complete();
        });
        emitter.onError(ex -> {
            log.error("Error en conexion SSE para userId={}: {}", userId, ex.getMessage());
            sseEmitterRegistry.removeEmitter(userId, emitter);
        });

        // Catch-up (fase 5, sse-multipod-fanout §6): lo generado mientras el usuario
        // estaba desconectado ya vive en Postgres como SENT (no leidas); se encola
        // por el emitter recien registrado via el propio registro — entrega LOCAL
        // directa, NUNCA por el fanout entre pods (WebNotificationOutPort): lo
        // pendiente solo interesa a la conexion que acaba de abrirse en este pod.
        // Como mucho una pagina: las catchup-size no leidas MAS RECIENTES; el resto
        // sigue accesible por el GET /notifications paginado. La query devuelve
        // DESC por fecha: se invierte para encolar en orden cronologico. El id de
        // cada evento SSE = id de la notificacion (dedupe en cliente). En este
        // punto la respuesta aun no esta materializada por Spring, asi que los
        // send() se bufferizan sin fallar: el contador son eventos ENCOLADOS, no
        // entrega confirmada.
        //
        // Best-effort: si la consulta lanza (p. ej. Postgres caido) NO se propaga —
        // propagar dejaria un emitter zombi en el registro (Spring nunca llegaria a
        // inicializar la respuesta y los push en vivo se encolarian en un buffer
        // muerto). Establecer la conexion es lo prioritario; lo pendiente se
        // recupera en la proxima reconexion o por el GET paginado.
        try {
            NotificationPage pending = listNotificationsUseCase.list(
                    new ListNotificationsQuery(xUserId, "WEB", "SENT", 0, catchupSize));
            int caughtUp = sseEmitterRegistry.catchUp(userId, pending.content().reversed());
            if (caughtUp > 0) {
                log.info("Catch-up SSE: {} notificaciones no leidas encoladas para userId={}",
                        caughtUp, userId);
            }
        } catch (RuntimeException ex) {
            log.warn("Catch-up SSE fallido para userId={} (el stream sigue abierto): {}",
                    userId, ex.getMessage());
        }

        // Generics borrados en runtime: SseEmitter es manejado por Spring MVC correctamente
        return (ResponseEntity<String>) (ResponseEntity<?>) ResponseEntity.ok(emitter);
    }
}
