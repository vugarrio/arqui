package es.ugarrio.arqui.notification.output;

import es.ugarrio.arqui.notification.domain.model.Notification;

import java.util.List;

/**
 * Puerto de salida para el registro de conexiones SSE.
 *
 * Necesario para desacoplar el adaptador REST (NotificationRestController) del
 * registro local de conexiones (LocalSseConnectionRegistry) sin violar la
 * restriccion que impide dependencias directas entre modulos de infraestructura.
 *
 * Flujo:
 *   NotificationRestController (infra-input-rest)
 *       -> SseConnectionRegistry (application)
 *           <- LocalSseConnectionRegistry (infra-output-channels)
 *
 * Tipado con {@link SseConnection} (D-1, cierra la desviación): el puerto ya no
 * conoce SseEmitter ni ninguna otra clase de Spring Web MVC — el adapter REST
 * traduce SseEmitter ↔ SseConnection en el borde.
 */
public interface SseConnectionRegistry {

    void register(String userId, SseConnection connection);

    /**
     * Retira la conexion del usuario SOLO si la indicada sigue siendo la
     * activa (retirada condicional por identidad). Evita la carrera de reconexion:
     * el cierre de la conexion reemplazada dispara su callback de finalización
     * tardío, que NO debe borrar la conexion nueva registrada bajo la misma clave.
     *
     * @param userId     identificador del usuario
     * @param connection la conexion que solicita su propia retirada
     */
    void remove(String userId, SseConnection connection);

    /**
     * Catch-up al abrir el stream (fase 5, sse-multipod-fanout §6): encola las
     * notificaciones pendientes por la conexion LOCAL recien registrada de este
     * pod, en el orden recibido. Entrega directa por la conexion: NUNCA atraviesa
     * el fanout entre pods (WebNotification), sea cual sea el valor de
     * notification.web.fanout — lo pendiente solo interesa al usuario que acaba
     * de reconectar a ESTE proceso.
     *
     * Semantica del resultado: son eventos INTENTADOS/encolados, no entrega
     * confirmada. En el flujo tipico (conexion recien creada cuya respuesta aun
     * no materializo el servidor) los envios se bufferizan sin poder fallar; la
     * deteccion de conexion muerta aplica a la entrega en vivo posterior a la
     * inicializacion. Si aun asi un envio falla (conexion ya completada o
     * inicializada y rota), el catch-up se interrumpe, el registro retira la
     * conexion y el resto queda en Postgres para el siguiente catch-up.
     *
     * @param userId  identificador del usuario reconectado
     * @param pending notificaciones no leidas a encolar, en orden de entrega
     * @return cuantas se llegaron a encolar/intentar (0..pending.size())
     */
    int catchUp(String userId, List<Notification> pending);
}
