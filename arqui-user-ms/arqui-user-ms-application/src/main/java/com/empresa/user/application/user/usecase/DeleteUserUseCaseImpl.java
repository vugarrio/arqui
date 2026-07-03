package com.empresa.user.application.user.usecase;

import com.empresa.user.application.port.in.user.DeleteUserUseCase;
import com.empresa.user.application.port.out.persistence.UserRepository;
import com.empresa.user.domain.model.UserId;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RequiredArgsConstructor
public class DeleteUserUseCaseImpl implements DeleteUserUseCase {

    private final UserRepository userRepository;

    @Override
    public void execute(UserId id) {
        log.debug("[DeleteUser] IN  id={}", id);
        // En un mundo real quizás validamos si existe o lanzamos UserNotFoundException
        // o permitimos la idempotencia del delete (que no falle si no está).
        userRepository.deleteById(id);
        log.debug("[DeleteUser] OUT id={} deleted", id);
    }
}
