package com.empresa.user.application.user.usecase;

import com.empresa.user.application.port.in.user.GetUserUseCase;
import com.empresa.user.application.port.out.persistence.UserRepository;
import com.empresa.user.domain.exception.UserNotFoundException;
import com.empresa.user.domain.model.User;
import com.empresa.user.domain.model.UserId;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@RequiredArgsConstructor
public class GetUserUseCaseImpl implements GetUserUseCase {

    private final UserRepository userRepository;

    @Override
    public User execute(UserId id) {
        log.debug("[GetUser] IN  id={}", id);
        var user = userRepository.findById(id)
                .orElseThrow(() -> new UserNotFoundException(id));
        log.debug("[GetUser] OUT id={} email={} status={}", user.id(), user.email(), user.status());
        return user;
    }
}
