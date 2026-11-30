package es.ugarrio.arqui.user.application.user.usecase;

import es.ugarrio.arqui.user.application.port.in.user.CreateUserUseCase;
import es.ugarrio.arqui.user.application.port.out.persistence.UserRepository;
import es.ugarrio.arqui.user.application.port.out.security.PasswordEncoderPort;
import es.ugarrio.arqui.user.application.user.command.CreateUserCommand;
import es.ugarrio.arqui.user.domain.model.User;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

// NO usar @Service ni @Transactional aquí. Esta es la capa de Aplicación pura.
// Spring configurará el Bean en BeanConfiguration.
@Slf4j
@RequiredArgsConstructor
public class CreateUserUseCaseImpl implements CreateUserUseCase {

    private final UserRepository userRepository;
    private final PasswordEncoderPort passwordEncoder;

    @Override
    public User execute(CreateUserCommand command) {
        log.debug("[CreateUser] IN  email={} firstName={} lastName={}",
                command.email(), command.firstName(), command.lastName());

        String passwordHash = passwordEncoder.encode(command.rawPassword());
        var user = User.create(
                command.firstName(),
                command.lastName(),
                command.email(),
                command.address(),
                passwordHash
        );
        var saved = userRepository.save(user);

        log.debug("[CreateUser] OUT id={} email={} status={}", saved.id(), saved.email(), saved.status());
        return saved;
    }
}
