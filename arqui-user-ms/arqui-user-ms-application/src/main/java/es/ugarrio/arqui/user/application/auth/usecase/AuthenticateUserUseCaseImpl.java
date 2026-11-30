package es.ugarrio.arqui.user.application.auth.usecase;

import es.ugarrio.arqui.user.application.auth.command.AuthenticateCommand;
import es.ugarrio.arqui.user.application.port.in.auth.AuthenticateUserUseCase;
import es.ugarrio.arqui.user.application.port.out.persistence.UserRepository;
import es.ugarrio.arqui.user.application.port.out.security.PasswordEncoderPort;
import es.ugarrio.arqui.user.application.port.out.security.TokenGenerator;
import es.ugarrio.arqui.user.domain.exception.InvalidCredentialsException;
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
