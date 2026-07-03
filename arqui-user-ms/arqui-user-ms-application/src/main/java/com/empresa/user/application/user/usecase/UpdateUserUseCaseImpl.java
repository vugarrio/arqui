package com.empresa.user.application.user.usecase;

import com.empresa.user.application.port.in.user.UpdateUserUseCase;
import com.empresa.user.application.port.out.persistence.UserRepository;
import com.empresa.user.application.user.command.UpdateUserCommand;
import com.empresa.user.domain.exception.UserNotFoundException;
import com.empresa.user.domain.model.User;
import com.empresa.user.domain.model.UserId;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RequiredArgsConstructor
public class UpdateUserUseCaseImpl implements UpdateUserUseCase {

    private final UserRepository userRepository;

    @Override
    public User execute(UserId id, UpdateUserCommand command) {
        log.debug("[UpdateUser] IN  id={} firstName={} lastName={}", id, command.firstName(), command.lastName());

        var existingUser = userRepository.findById(id)
                .orElseThrow(() -> new UserNotFoundException(id));

        var updatedUser = existingUser.updateDetails(
                command.firstName(),
                command.lastName(),
                command.address()
        );

        var saved = userRepository.save(updatedUser);
        log.debug("[UpdateUser] OUT id={} firstName={} lastName={}", saved.id(), saved.firstName(), saved.lastName());
        return saved;
    }
}
