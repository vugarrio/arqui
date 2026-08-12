package es.ugarrio.arqui.user.infrastructure.security;

import es.ugarrio.arqui.user.application.port.out.security.PasswordEncoderPort;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class BcryptPasswordEncoderAdapter implements PasswordEncoderPort {
    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder();
    @Override public String encode(String rawPassword) { return bcrypt.encode(rawPassword); }
    @Override public boolean matches(String rawPassword, String encodedPassword) { return bcrypt.matches(rawPassword, encodedPassword); }
}
