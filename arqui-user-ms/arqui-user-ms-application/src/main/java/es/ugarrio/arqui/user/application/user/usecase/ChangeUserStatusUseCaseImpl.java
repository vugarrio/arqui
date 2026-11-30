package es.ugarrio.arqui.user.application.user.usecase;

import es.ugarrio.arqui.user.application.port.in.user.ChangeUserStatusUseCase;
import es.ugarrio.arqui.user.application.port.out.persistence.UserRepository;
import es.ugarrio.arqui.user.domain.exception.UserNotFoundException;
import es.ugarrio.arqui.user.domain.model.UserId;
import es.ugarrio.arqui.user.domain.model.UserStatus;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

// NO usar @Service ni @Transactional aquí. Esta es la capa de Aplicación pura.
// Spring configurará el Bean en BeanConfiguration.
@Slf4j
@RequiredArgsConstructor
public class ChangeUserStatusUseCaseImpl implements ChangeUserStatusUseCase {

    private final UserRepository userRepository;

    @Override
    public void execute(UserId id, UserStatus newStatus) {
        log.debug("[ChangeUserStatus] IN  id={} newStatus={}", id, newStatus);
        var user = userRepository.findById(id)
                .orElseThrow(() -> new UserNotFoundException(id));

        var updated = user.withStatus(newStatus);
        userRepository.save(updated);
        log.debug("[ChangeUserStatus] OUT id={} previousStatus={} newStatus={}", id, user.status(), newStatus);
    }
}
