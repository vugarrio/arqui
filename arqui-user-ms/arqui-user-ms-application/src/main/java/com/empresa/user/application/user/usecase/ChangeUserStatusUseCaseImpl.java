package com.empresa.user.application.user.usecase;

import com.empresa.user.application.port.in.user.ChangeUserStatusUseCase;
import com.empresa.user.application.port.out.persistence.UserRepository;
import com.empresa.user.domain.exception.UserNotFoundException;
import com.empresa.user.domain.model.UserId;
import com.empresa.user.domain.model.UserStatus;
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
