package es.ugarrio.arqui.notification.output;

/**
 * Conexión SSE abstraída de la tecnología de transporte (D-1). El adapter REST crea
 * la conexión real (hoy un {@code SseEmitter} de Spring MVC) y la envuelve aquí antes
 * de cruzar hacia {@code application}; {@link SseConnectionRegistry} solo necesita
 * identidad — registrar, retirar por identidad, hacer catch-up — nunca envía por ella
 * directamente, así que un token opaco basta y el puerto queda sin ninguna clase de
 * Spring. El adapter que la registró es el único que sabe qué hay dentro y cómo
 * enviar por ella.
 */
public record SseConnection(Object handle) {

    public SseConnection {
        if (handle == null) {
            throw new IllegalArgumentException("La conexión SSE requiere un handle");
        }
    }
}
