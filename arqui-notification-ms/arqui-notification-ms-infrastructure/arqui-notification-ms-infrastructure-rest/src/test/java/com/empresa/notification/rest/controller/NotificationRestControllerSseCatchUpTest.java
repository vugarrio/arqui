package com.empresa.notification.rest.controller;

import com.empresa.notification.domain.model.Notification;
import com.empresa.notification.domain.model.NotificationChannel;
import com.empresa.notification.domain.model.NotificationContent;
import com.empresa.notification.domain.model.NotificationId;
import com.empresa.notification.domain.model.NotificationPriority;
import com.empresa.notification.domain.model.NotificationStatus;
import com.empresa.notification.domain.model.RecipientContact;
import com.empresa.notification.domain.model.UserId;
import com.empresa.notification.output.SseEmitterRegistryPort;
import com.empresa.notification.rest.mapper.NotificationRestMapper;
import com.empresa.notification.usecase.GetNotificationUseCase;
import com.empresa.notification.usecase.ListNotificationsQuery;
import com.empresa.notification.usecase.ListNotificationsUseCase;
import com.empresa.notification.usecase.MarkNotificationAsReadUseCase;
import com.empresa.notification.usecase.NotificationPage;
import com.empresa.notification.usecase.SendBulkNotificationUseCase;
import com.empresa.notification.usecase.SendNotificationUseCase;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Test unitario del catch-up SSE (fase 5, sse-multipod-fanout §6): al abrir el
 * stream, el controller consulta las notificaciones WEB no leidas (SENT) del
 * usuario y las delega al registro LOCAL via SseEmitterRegistryPort.catchUp en
 * orden cronologico (la query devuelve DESC y el controller la invierte).
 * Entrega local directa: el catch-up nunca pasa por el fanout entre pods.
 */
class NotificationRestControllerSseCatchUpTest {

    private ListNotificationsUseCase listNotificationsUseCase;
    private SseEmitterRegistryPort sseEmitterRegistry;
    private NotificationRestController controller;

    private final UUID userId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        listNotificationsUseCase = mock(ListNotificationsUseCase.class);
        sseEmitterRegistry = mock(SseEmitterRegistryPort.class);
        controller = new NotificationRestController(
                mock(SendNotificationUseCase.class),
                mock(SendBulkNotificationUseCase.class),
                mock(GetNotificationUseCase.class),
                listNotificationsUseCase,
                mock(MarkNotificationAsReadUseCase.class),
                mock(NotificationRestMapper.class),
                sseEmitterRegistry);
        // Fase 6: la identidad del stream sale del sub del JWT validado, no de cabeceras
        Jwt jwt = Jwt.withTokenValue("t")
                .header("alg", "RS256")
                .subject(userId.toString())
                .claim("email", "ana@example.com")
                .claim("roles", List.of("ROLE_USER"))
                .build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
    }

    @AfterEach
    void limpiarContexto() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("al abrir el stream consulta las WEB SENT del usuario (pagina 0, tope 50) y delega el catch-up al registro en orden cronologico")
    void delegaElCatchUpAlRegistroTrasRegistrarElEmitter() {
        Notification newer = webSentNotification("Pedido entregado");
        Notification older = webSentNotification("Pedido enviado");
        // La query de persistencia devuelve created_at DESC: la mas nueva primero
        when(listNotificationsUseCase.list(any())).thenReturn(
                NotificationPage.of(List.of(newer, older), 0, 50, 2));

        controller.streamNotifications();

        ArgumentCaptor<ListNotificationsQuery> queryCaptor =
                ArgumentCaptor.forClass(ListNotificationsQuery.class);
        verify(listNotificationsUseCase).list(queryCaptor.capture());
        assertThat(queryCaptor.getValue().userId()).isEqualTo(userId);
        assertThat(queryCaptor.getValue().channel()).isEqualTo("WEB");
        assertThat(queryCaptor.getValue().status()).isEqualTo("SENT");
        assertThat(queryCaptor.getValue().page()).isZero();
        assertThat(queryCaptor.getValue().size()).isEqualTo(50);

        // Primero se registra el emitter; despues el catch-up, invertido a orden
        // cronologico (la mas antigua primero). Captor en vez de matching por
        // equals: List.reversed() devuelve una vista, no un List.of.
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Notification>> pendingCaptor =
                ArgumentCaptor.forClass((Class<List<Notification>>) (Class<?>) List.class);
        var order = inOrder(sseEmitterRegistry);
        order.verify(sseEmitterRegistry).registerEmitter(
                eq(userId.toString()), any(SseEmitter.class));
        order.verify(sseEmitterRegistry).catchUp(
                eq(userId.toString()), pendingCaptor.capture());
        assertThat(pendingCaptor.getValue()).containsExactly(older, newer);
    }

    @Test
    @DisplayName("sin pendientes delega una lista vacia (el registro no empuja nada)")
    void sinPendientesDelegaListaVacia() {
        when(listNotificationsUseCase.list(any())).thenReturn(
                NotificationPage.of(List.of(), 0, 50, 0));

        controller.streamNotifications();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Notification>> pendingCaptor =
                ArgumentCaptor.forClass((Class<List<Notification>>) (Class<?>) List.class);
        verify(sseEmitterRegistry).catchUp(eq(userId.toString()), pendingCaptor.capture());
        assertThat(pendingCaptor.getValue()).isEmpty();
    }

    @Test
    @DisplayName("si la consulta de pendientes falla, el stream se abre igual (best-effort: sin emitter zombi)")
    void siLaConsultaFallaElStreamSeAbreIgual() {
        when(listNotificationsUseCase.list(any()))
                .thenThrow(new RuntimeException("Postgres caido"));

        // No propaga: propagar dejaria el emitter registrado pero sin respuesta
        // inicializada por Spring (zombi que bufferiza pushes en silencio)
        assertThatCode(() -> controller.streamNotifications())
                .doesNotThrowAnyException();

        verify(sseEmitterRegistry).registerEmitter(eq(userId.toString()), any(SseEmitter.class));
    }

    private Notification webSentNotification(String subject) {
        return new Notification(
                NotificationId.of(UUID.randomUUID()),
                UserId.of(userId),
                new NotificationChannel.Web(userId.toString()),
                new NotificationStatus.Sent(Instant.now()),
                NotificationPriority.NORMAL,
                NotificationContent.of(subject, "cuerpo"),
                RecipientContact.of(userId.toString()),
                Instant.now(),
                Instant.now(),
                null);
    }
}
