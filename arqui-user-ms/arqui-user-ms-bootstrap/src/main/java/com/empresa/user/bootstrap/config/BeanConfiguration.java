package com.empresa.user.bootstrap.config;

import com.empresa.user.application.auth.usecase.AuthenticateUserUseCaseImpl;
import com.empresa.user.application.port.in.auth.AuthenticateUserUseCase;
import com.empresa.user.application.port.in.user.*;
import com.empresa.user.application.port.out.persistence.RoleRepository;
import com.empresa.user.application.port.out.persistence.UserRepository;
import com.empresa.user.application.port.out.security.PasswordEncoderPort;
import com.empresa.user.application.port.out.security.TokenGenerator;
import com.empresa.user.application.user.usecase.*;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class BeanConfiguration {





    @Bean
    public CreateUserUseCase createUserUseCase(UserRepository userRepository, PasswordEncoderPort passwordEncoder) {
        return new CreateUserUseCaseImpl(userRepository, passwordEncoder);
    }
    @Bean
    public GetUserUseCase getUserUseCase(UserRepository userRepository) { return new GetUserUseCaseImpl(userRepository); }
    @Bean
    public UpdateUserUseCase updateUserUseCase(UserRepository userRepository) { return new UpdateUserUseCaseImpl(userRepository); }
    @Bean
    public DeleteUserUseCase deleteUserUseCase(UserRepository userRepository) { return new DeleteUserUseCaseImpl(userRepository); }
    @Bean
    public AuthenticateUserUseCase authenticateUserUseCase(UserRepository userRepository, PasswordEncoderPort passwordEncoder, TokenGenerator tokenGenerator) {
        return new AuthenticateUserUseCaseImpl(userRepository, passwordEncoder, tokenGenerator);
    }
    @Bean
    public AssignRolesUseCase assignRolesUseCase(UserRepository userRepository, RoleRepository roleRepository) {
        return new AssignRolesUseCaseImpl(userRepository, roleRepository);
    }

    @Bean
    public ListUsersUseCase listUsersUseCase(UserRepository userRepository) {
        return new ListUsersUseCaseImpl(userRepository);
    }

    @Bean
    public ListRolesUseCase listRolesUseCase(RoleRepository roleRepository) {
        return new ListRolesUseCaseImpl(roleRepository);
    }

    @Bean
    public ChangeUserStatusUseCase changeUserStatusUseCase(UserRepository userRepository) {
        return new ChangeUserStatusUseCaseImpl(userRepository);
    }
}
