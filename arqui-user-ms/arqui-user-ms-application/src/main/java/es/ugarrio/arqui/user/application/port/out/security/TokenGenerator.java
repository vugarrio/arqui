package es.ugarrio.arqui.user.application.port.out.security;

import es.ugarrio.arqui.user.domain.model.User;

/**
 * Output port for JWT generation.
 * The application layer uses this contract; infrastructure provides the implementation.
 */
public interface TokenGenerator {
    String generate(User user);
}
