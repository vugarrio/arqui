package com.empresa.user.application.port.out.security;

import com.empresa.user.domain.model.User;

/**
 * Output port for JWT generation.
 * The application layer uses this contract; infrastructure provides the implementation.
 */
public interface TokenGenerator {
    String generate(User user);
}
