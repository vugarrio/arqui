package com.empresa.user.application.user.usecase;

import com.empresa.user.application.port.in.user.AssignRolesUseCase;
import com.empresa.user.application.port.out.persistence.RoleRepository;
import com.empresa.user.application.port.out.persistence.UserRepository;
import com.empresa.user.application.user.command.AssignRolesCommand;
import com.empresa.user.domain.exception.DomainException;
import com.empresa.user.domain.model.Role;
import com.empresa.user.domain.model.User;
import com.empresa.user.domain.model.UserId;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Slf4j
@RequiredArgsConstructor
public class AssignRolesUseCaseImpl implements AssignRolesUseCase {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;

    @Override
    public User execute(AssignRolesCommand command) {
        log.debug("[AssignRoles] IN  userId={} roles={}", command.userId(), command.roleNames());

        User user = userRepository.findById(UserId.of(command.userId()))
                .orElseThrow(() -> new DomainException("User not found with id: " + command.userId()));

        List<Role> foundRoles = roleRepository.findAllByNameIn(command.roleNames());

        if (foundRoles.size() != command.roleNames().size()) {
            Set<String> foundRoleNames = new HashSet<>();
            foundRoles.forEach(r -> foundRoleNames.add(r.name()));

            List<String> missingRoles = command.roleNames().stream()
                    .filter(name -> !foundRoleNames.contains(name))
                    .toList();

            throw new DomainException("The following roles do not exist: " + missingRoles);
        }

        User updatedUser = user.withRoles(new HashSet<>(foundRoles));
        var saved = userRepository.save(updatedUser);
        log.debug("[AssignRoles] OUT userId={} assignedRoles={}", saved.id(),
                saved.roles().stream().map(Role::name).toList());
        return saved;
    }
}
