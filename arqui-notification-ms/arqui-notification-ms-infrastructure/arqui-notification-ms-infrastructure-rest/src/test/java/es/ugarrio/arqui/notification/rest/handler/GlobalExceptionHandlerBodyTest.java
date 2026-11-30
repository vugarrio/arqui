package es.ugarrio.arqui.notification.rest.handler;

import es.ugarrio.arqui.notification.rest.model.BulkNotificationRequest;
import es.ugarrio.arqui.notification.rest.model.ErrorResponse;
import es.ugarrio.arqui.notification.rest.model.SendNotificationRequest;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.mock.http.MockHttpInputMessage;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * Un cuerpo que Jackson no puede deserializar es culpa del cliente, no del servidor.
 *
 * Antes de este handler, un enum fuera del contrato ("channel": "TELEPATIA") salia como
 * 500 INTERNAL_ERROR mientras que el mismo cuerpo sin campos obligatorios ya daba 400:
 * el codigo HTTP dependia de QUE parte del cuerpo estuviera mal.
 *
 * Los tests provocan la excepcion REAL deserializando con Jackson en vez de construirla
 * a mano. No es ceremonia: los enums del contrato llevan un @JsonCreator, asi que el
 * fallo llega como ValueInstantiationException y no como InvalidFormatException — una
 * excepcion fabricada a mano habria dado por bueno un handler que en produccion no
 * acertaba el detalle.
 */
class GlobalExceptionHandlerBodyTest {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();
    private final HttpServletRequest request = mock(HttpServletRequest.class);

    /** Deserializa de verdad y envuelve el fallo como hace Spring al leer el cuerpo. */
    private static HttpMessageNotReadableException alLeer(String json, Class<?> tipo) {
        try {
            MAPPER.readValue(json, tipo);
            throw new AssertionError("Se esperaba que Jackson rechazara este cuerpo: " + json);
        } catch (RuntimeException jacksonError) {
            return new HttpMessageNotReadableException(
                    "JSON parse error", jacksonError, new MockHttpInputMessage(json.getBytes()));
        }
    }

    private ErrorResponse manejar(String json, Class<?> tipo) {
        ResponseEntity<ErrorResponse> response = handler.handleUnreadableBody(alLeer(json, tipo), request);
        assertThat(response.getStatusCode())
                .as("un cuerpo ilegible es error del cliente")
                .isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().getCode()).isEqualTo("VALIDATION_ERROR");
        return response.getBody();
    }

    @Test
    @DisplayName("Un canal fuera del contrato responde 400, no 500")
    void canalInvalidoEsBadRequest() {
        ErrorResponse error = manejar("""
                {"userId":"aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa","channel":"TELEPATIA",
                 "priority":"HIGH","body":"x","recipientContact":"a@b.es"}""",
                SendNotificationRequest.class);

        assertThat(error.getDetails()).singleElement().asString()
                .contains("channel")
                .contains("TELEPATIA")
                .contains("EMAIL", "SMS", "WEB");
    }

    @Test
    @DisplayName("Tambien con la prioridad: el fallo no era exclusivo del canal")
    void prioridadInvalidaEsBadRequest() {
        ErrorResponse error = manejar("""
                {"userId":"aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa","channel":"EMAIL",
                 "priority":"URGENTISIMA","body":"x","recipientContact":"a@b.es"}""",
                SendNotificationRequest.class);

        assertThat(error.getDetails()).singleElement().asString()
                .contains("priority")
                .contains("URGENTISIMA")
                .contains("CRITICAL", "HIGH", "NORMAL", "LOW");
    }

    @Test
    @DisplayName("El detalle no filtra la clase Java que fallo al construirse")
    void detalleNoFiltraTiposInternos() {
        ErrorResponse error = manejar("""
                {"userId":"aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa","channel":"TELEPATIA",
                 "priority":"HIGH","body":"x","recipientContact":"a@b.es"}""",
                SendNotificationRequest.class);

        assertThat(error.getDetails()).singleElement().asString()
                .doesNotContain("SendNotificationRequest")
                .doesNotContain("ChannelEnum")
                .doesNotContain("Exception");
    }

    @Test
    @DisplayName("En un envio en bloque, la ruta senala que elemento de la lista falla")
    void rutaConIndiceEnBulk() {
        ErrorResponse error = manejar("""
                {"notifications":[
                  {"userId":"aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa","channel":"EMAIL",
                   "priority":"HIGH","body":"ok","recipientContact":"a@b.es"},
                  {"userId":"aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa","channel":"PALOMA",
                   "priority":"HIGH","body":"x","recipientContact":"a@b.es"}]}""",
                BulkNotificationRequest.class);

        assertThat(error.getDetails()).singleElement().asString()
                .contains("notifications")
                .contains("[1]")
                .contains("channel")
                .contains("PALOMA");
    }

    @Test
    @DisplayName("Un JSON mal formado tambien es 400, con detalle generico")
    void jsonMalFormadoEsBadRequest() {
        ErrorResponse error = manejar("{\"userId\":", SendNotificationRequest.class);

        assertThat(error.getDetails()).singleElement().asString()
                .contains("no es un JSON valido");
    }

    @Test
    @DisplayName("Un tipo que no encaja (numero donde va un UUID) tambien es 400")
    void tipoQueNoEncajaEsBadRequest() {
        ErrorResponse error = manejar("""
                {"userId":"no-soy-un-uuid","channel":"EMAIL","priority":"HIGH",
                 "body":"x","recipientContact":"a@b.es"}""",
                SendNotificationRequest.class);

        assertThat(error.getDetails()).singleElement().asString()
                .contains("userId");
    }
}
