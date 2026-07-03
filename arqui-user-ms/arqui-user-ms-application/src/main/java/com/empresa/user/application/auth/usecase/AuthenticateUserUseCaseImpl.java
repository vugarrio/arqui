package com.empresa.user.application.auth.usecase;

import com.empresa.user.application.auth.command.AuthenticateCommand;
import com.empresa.user.application.port.in.auth.AuthenticateUserUseCase;
import com.empresa.user.application.port.out.persistence.UserRepository;
import com.empresa.user.application.port.out.security.PasswordEncoderPort;
import com.empresa.user.application.port.out.security.TokenGenerator;
import com.empresa.user.domain.exception.InvalidCredentialsException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

// No @Service — Spring bean configured manually in BeanConfiguration
@Slf4j
@RequiredArgsConstructor
public class AuthenticateUserUseCaseImpl implements AuthenticateUserUseCase {

    private final UserRepository userRepository;
    private final PasswordEncoderPort passwordEncoder;
    private final TokenGenerator tokenGenerator;

    @Override
    public String execute(AuthenticateCommand command) {
        log.debug("[AuthenticateUser] IN  email={}", command.email()); // never log password

        var user = userRepository.findByEmail(command.email())
                .orElseThrow(InvalidCredentialsException::new); // don't leak "user not found"

        if (!passwordEncoder.matches(command.rawPassword(), user.passwordHash())) {
            throw new InvalidCredentialsException();
        }

        var token = tokenGenerator.generate(user);
        log.debug("[AuthenticateUser] OUT email={} userId={} status={}", user.email(), user.id(), user.status());
        return token;
    }
}
