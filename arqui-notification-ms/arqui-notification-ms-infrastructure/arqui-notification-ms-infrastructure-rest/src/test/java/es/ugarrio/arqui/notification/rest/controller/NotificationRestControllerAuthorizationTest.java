package es.ugarrio.arqui.notification.rest.controller;

import es.ugarrio.arqui.notification.domain.exception.NotificationNotFoundException;
import es.ugarrio.arqui.notification.domain.model.Notification;
import es.ugarrio.arqui.notification.domain.model.NotificationChannel;
import es.ugarrio.arqui.notification.domain.model.NotificationContent;
import es.ugarrio.arqui.notification.domain.model.NotificationId;
import es.ugarrio.arqui.notification.domain.model.NotificationPriority;
import es.ugarrio.arqui.notification.domain.model.NotificationStatus;
import es.ugarrio.arqui.notification.domain.model.RecipientContact;
import es.ugarrio.arqui.notification.domain.model.UserId;
import es.ugarrio.arqui.notification.output.SseConnectionRegistry;
import es.ugarrio.arqui.notification.rest.mapper.NotificationRestMapper;
import es.ugarrio.arqui.notification.usecase.GetNotificationUseCase;
import es.ugarrio.arqui.notification.usecase.ListNotificationsUseCase;
import es.ugarrio.arqui.notification.usecase.MarkNotificationAsReadUseCase;
import es.ugarrio.arqui.notification.usecase.NotificationPage;
import es.ugarrio.arqui.notification.usecase.SendBulkNotificationUseCase;
import es.ugarrio.arqui.notification.usecase.SendNotificationUseCase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Autorización de la fase 6: la identidad sale SIEMPRE del sub del JWT validado.
 * ROLE_USER solo opera sobre sus propias notificaciones (403 en la lista, 404 en
 * los accesos por id ajenos: no se revela existencia); el envío es de ROLE_ADMIN
 * vía @PreAuthorize (method security activa por el starter — el 403 HTTP real se
 * verifica en vivo en la Task 8).
 */
class NotificationRestControllerAuthorizationTest {

    private GetNotificationUseCase getNotificationUseCase;
    private ListNotificationsUseCase listNotificationsUseCase;
    private MarkNotificationAsReadUseCase markNotificationAsReadUseCase;
    private NotificationRestMapper mapper;
    private NotificationRestController controller;

    private final UUID ownUserId = UUID.randomUUID();
    private final UUID otherUserId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        getNotificationUseCase = mock(GetNotificationUseCase.class);
        listNotificationsUseCase = mock(ListNotificationsUseCase.class);
        markNotificationAsReadUseCase = mock(MarkNotificationAsReadUseCase.class);
        mapper = mock(NotificationRestMapper.class);
        controller = new NotificationRestController(
                mock(SendNotificationUseCase.class),
                mock(SendBulkNotificationUseCase.class),
                getNotificationUseCase,
                listNotificationsUseCase,
                markNotificationAsReadUseCase,
                mapper,
                mock(SseConnectionRegistry.class));
    }

    @AfterEach
    void limpiarContexto() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("ROLE_USER no puede listar notificaciones de otro userId (403)")
    void listarNotificacionesAjenasComoUserLanza() {
        autenticadoComo(ownUserId, "ROLE_USER");

        assertThatExceptionOfType(AccessDeniedException.class)
                .isThrownBy(() -> controller.listNotifications(otherUserId, null, null, 0, 20));

        verify(listNotificationsUseCase, never()).list(any());
    }

    @Test
    @DisplayName("ROLE_USER lista sus propias notificaciones")
    void listarNotificacionesPropiasComoUserFunciona() {
        autenticadoComo(ownUserId, "ROLE_USER");
        when(listNotificationsUseCase.list(any())).thenReturn(NotificationPage.of(List.of(), 0, 20, 0));

        var response = controller.listNotifications(ownUserId, null, null, 0, 20);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
    }

    @Test
    @DisplayName("ROLE_ADMIN puede listar notificaciones de cualquier userId")
    void listarNotificacionesAjenasComoAdminFunciona() {
        autenticadoComo(ownUserId, "ROLE_ADMIN");
        when(listNotificationsUseCase.list(any())).thenReturn(NotificationPage.of(List.of(), 0, 20, 0));

        var response = controller.listNotifications(otherUserId, null, null, 0, 20);

        assertThat(response.getStatusCode().value()).isEqualTo(200);
    }

    @Test
    @DisplayName("markAsRead de una notificacion ajena responde como no encontrada (sin marcar nada)")
    void marcarComoLeidaUnaNotificacionAjenaLanzaNotFound() {
        autenticadoComo(ownUserId, "ROLE_USER");
        Notification ajena = webNotificationDe(otherUserId);
        when(getNotificationUseCase.findById(any())).thenReturn(Optional.of(ajena));

        assertThatExceptionOfType(NotificationNotFoundException.class)
                .isThrownBy(() -> controller.markNotificationAsRead(UUID.randomUUID()));

        verify(markNotificationAsReadUseCase, never()).markAsRead(any());
    }

    @Test
    @DisplayName("markAsRead de una notificacion propia delega en el use case")
    void marcarComoLeidaUnaNotificacionPropiaFunciona() {
        autenticadoComo(ownUserId, "ROLE_USER");
        Notification propia = webNotificationDe(ownUserId);
        when(getNotificationUseCase.findById(any())).thenReturn(Optional.of(propia));
        when(markNotificationAsReadUseCase.markAsRead(any())).thenReturn(propia);

        var response = controller.markNotificationAsRead(propia.getId().id());

        assertThat(response.getStatusCode().value()).isEqualTo(200);
        verify(markNotificationAsReadUseCase).markAsRead(propia.getId());
    }

    @Test
    @DisplayName("GET por id de una notificacion ajena responde 404 para ROLE_USER (no se revela existencia)")
    void obtenerNotificacionAjenaComoUserEs404() {
        autenticadoComo(ownUserId, "ROLE_USER");
        Notification ajena = webNotificationDe(otherUserId);
        when(getNotificationUseCase.findById(any())).thenReturn(Optional.of(ajena));

        var response = controller.getNotification(ajena.getId().id());

        assertThat(response.getStatusCode().value()).isEqualTo(404);
    }

    @Test
    @DisplayName("GET por id de una notificacion ajena funciona para ROLE_ADMIN")
    void obtenerNotificacionAjenaComoAdminFunciona() {
        autenticadoComo(ownUserId, "ROLE_ADMIN");
        Notification ajena = webNotificationDe(otherUserId);
        when(getNotificationUseCase.findById(any())).thenReturn(Optional.of(ajena));
        // Sin stub, Optional.map(mapper::toResponse) daria empty (null) y falsearia un 404
        when(mapper.toResponse(ajena)).thenReturn(new es.ugarrio.arqui.notification.rest.model.NotificationResponse());

        var response = controller.getNotification(ajena.getId().id());

        assertThat(response.getStatusCode().value()).isEqualTo(200);
    }

    @Test
    @DisplayName("el envio individual y masivo exigen ROLE_ADMIN via @PreAuthorize")
    void elEnvioExigeRoleAdmin() throws NoSuchMethodException {
        var send = NotificationRestController.class.getMethod("sendNotification",
                es.ugarrio.arqui.notification.rest.model.SendNotificationRequest.class);
        var bulk = NotificationRestController.class.getMethod("sendBulkNotifications",
                es.ugarrio.arqui.notification.rest.model.BulkNotificationRequest.class);

        assertThat(send.getAnnotation(PreAuthorize.class).value()).contains("hasRole('ADMIN')");
        assertThat(bulk.getAnnotation(PreAuthorize.class).value()).contains("hasRole('ADMIN')");
    }

    private void autenticadoComo(UUID sub, String... roles) {
        Jwt jwt = Jwt.withTokenValue("t")
                .header("alg", "RS256")
                .subject(sub.toString())
                .claim("email", "user@example.com")
                .claim("roles", List.of(roles))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    private Notification webNotificationDe(UUID userId) {
        return new Notification(
                NotificationId.of(UUID.randomUUID()),
                UserId.of(userId),
                new NotificationChannel.Web(userId.toString()),
                new NotificationStatus.Sent(Instant.now()),
                NotificationPriority.NORMAL,
                NotificationContent.of("asunto", "cuerpo"),
                RecipientContact.of(userId.toString()),
                Instant.now(),
                Instant.now(),
                null);
    }
}
