package es.ugarrio.arqui.notification.rest.controller;

import es.ugarrio.arqui.platform.security.CurrentUser;
import es.ugarrio.arqui.notification.domain.exception.NotificationNotFoundException;
import es.ugarrio.arqui.notification.domain.model.Notification;
import es.ugarrio.arqui.notification.domain.model.NotificationId;
import es.ugarrio.arqui.notification.output.SseConnection;
import es.ugarrio.arqui.notification.output.SseConnectionRegistry;
import es.ugarrio.arqui.notification.rest.api.NotificationsApi;
import es.ugarrio.arqui.notification.rest.mapper.NotificationRestMapper;
import es.ugarrio.arqui.notification.rest.model.BulkNotificationRequest;
import es.ugarrio.arqui.notification.rest.model.BulkNotificationResponse;
import es.ugarrio.arqui.notification.rest.model.NotificationPageResponse;
import es.ugarrio.arqui.notification.rest.model.NotificationResponse;
import es.ugarrio.arqui.notification.rest.model.SendNotificationRequest;
import es.ugarrio.arqui.notification.usecase.GetNotificationUseCase;
import es.ugarrio.arqui.notification.usecase.ListNotificationsQuery;
import es.ugarrio.arqui.notification.usecase.ListNotificationsUseCase;
import es.ugarrio.arqui.notification.usecase.MarkNotificationAsReadUseCase;
import es.ugarrio.arqui.notification.usecase.NotificationPage;
import es.ugarrio.arqui.notification.usecase.SendBulkNotificationUseCase;
import es.ugarrio.arqui.notification.usecase.SendNotificationCommand;
import es.ugarrio.arqui.notification.usecase.SendNotificationUseCase;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.UUID;

/**
 * Adaptador REST de entrada. Implementa la interfaz generada por OpenAPI Generator.
 * NUNCA modifica la interfaz generada: el contrato es el YAML.
 *
 * El metodo streamNotifications() abre la conexion SSE del usuario, la envuelve en
 * un SseConnection y la registra en el SseConnectionRegistry (implementado por
 * LocalSseConnectionRegistry en infra-channels) y hace catch-up: empuja las
 * notificaciones WEB no leidas (status SENT) por la conexion recien abierta via
 * SseConnectionRegistry.catchUp — entrega LOCAL directa, nunca a traves del fanout entre pods
 * (sse-multipod-fanout §6). El stream no tiene timeout de servidor (SSE_TIMEOUT_MS = 0):
 * las conexiones muertas las retira el heartbeat del registro (sse-multipod-fanout §8).
 * La reconexion es cosa del cliente: arqui-web no usa EventSource nativo (no envia
 * cabeceras y aqui hace falta Authorization) sino fetchEventSource, y reabre el
 * stream por su cuenta tras un error releyendo el token vigente (useNotificationStream).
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
    private final SseConnectionRegistry sseConnectionRegistry;

    @Override
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<NotificationResponse> sendNotification(SendNotificationRequest sendNotificationRequest) {
        log.info("POST /notifications - userId={}, channel={}",
                sendNotificationRequest.getUserId(), sendNotificationRequest.getChannel());
        SendNotificationCommand command = mapper.toCommand(sendNotificationRequest);
        Notification notification = sendNotificationUseCase.send(command);
        return ResponseEntity.status(201).body(mapper.toResponse(notification));
    }

    @Override
    @PreAuthorize("hasRole('ADMIN')")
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
        CurrentUser user = CurrentUser.fromContext();
        // Una notificacion ajena responde 404, no 403: no se revela su existencia
        return getNotificationUseCase.findById(NotificationId.of(id))
                .filter(n -> user.isAdmin() || n.getUserId().id().equals(user.userId()))
                .map(mapper::toResponse)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @Override
    public ResponseEntity<NotificationPageResponse> listNotifications(
            UUID userId, String channel, String status, Integer page, Integer size) {

        log.debug("GET /notifications - userId={}, channel={}, status={}, page={}, size={}",
                userId, channel, status, page, size);

        // Fase 6: ROLE_USER solo consulta lo suyo; el 403 lo traduce el GlobalExceptionHandler
        CurrentUser user = CurrentUser.fromContext();
        if (!user.isAdmin() && !user.userId().equals(userId)) {
            throw new AccessDeniedException("ROLE_USER solo puede consultar sus propias notificaciones");
        }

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
        // Fase 6: marcar como leida es una accion del dueño — se lee y compara el
        // userId con el sub ANTES de marcar; una ajena responde como no encontrada
        CurrentUser user = CurrentUser.fromContext();
        NotificationId notificationId = NotificationId.of(id);
        Notification existing = getNotificationUseCase.findById(notificationId)
                .orElseThrow(() -> new NotificationNotFoundException(notificationId));
        if (!existing.getUserId().id().equals(user.userId())) {
            throw new NotificationNotFoundException(notificationId);
        }
        Notification notification = markNotificationAsReadUseCase.markAsRead(notificationId);
        return ResponseEntity.ok(mapper.toResponse(notification));
    }

    @Override
    @SuppressWarnings("unchecked")
    public ResponseEntity<String> streamNotifications() {
        // Fase 6: la identidad sale del sub del JWT validado; la cabecera x-user-id
        // que reenvia el gateway queda como traza y aqui se ignora por completo
        UUID subUserId = CurrentUser.fromContext().userId();
        log.info("Nueva conexion SSE registrada para userId={}", subUserId);
        String userId = subUserId.toString();

        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        SseConnection connection = new SseConnection(emitter);
        sseConnectionRegistry.register(userId, connection);

        // Cada callback pasa SU conexion: la retirada es condicional por identidad,
        // asi el onCompletion tardio de un emitter reemplazado no borra al nuevo.
        emitter.onCompletion(() -> {
            log.info("Conexion SSE completada para userId={}", userId);
            sseConnectionRegistry.remove(userId, connection);
        });
        // Con SSE_TIMEOUT_MS = 0 este callback nunca dispara (codigo muerto deliberado).
        emitter.onTimeout(() -> {
            log.info("Timeout SSE para userId={}", userId);
            sseConnectionRegistry.remove(userId, connection);
            emitter.complete();
        });
        emitter.onError(ex -> {
            log.error("Error en conexion SSE para userId={}: {}", userId, ex.getMessage());
            sseConnectionRegistry.remove(userId, connection);
        });

        // Catch-up (fase 5, sse-multipod-fanout §6): lo generado mientras el usuario
        // estaba desconectado ya vive en Postgres como SENT (no leidas); se encola
        // por el emitter recien registrado via el propio registro — entrega LOCAL
        // directa, NUNCA por el fanout entre pods (WebNotification): lo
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
                    new ListNotificationsQuery(subUserId, "WEB", "SENT", 0, catchupSize));
            int caughtUp = sseConnectionRegistry.catchUp(userId, pending.content().reversed());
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
