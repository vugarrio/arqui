package es.ugarrio.arqui.user.application.port.out.security;

/**
 * Output port for password encoding and verification.
 * Decouples BCrypt (infrastructure) from domain/application logic.
 */
public interface PasswordEncoderPort {
    String encode(String rawPassword);
    boolean matches(String rawPassword, String encodedPassword);
}
