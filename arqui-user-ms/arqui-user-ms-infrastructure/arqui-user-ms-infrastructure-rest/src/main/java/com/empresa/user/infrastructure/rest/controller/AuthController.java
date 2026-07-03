package com.empresa.user.infrastructure.rest.controller;

import com.empresa.user.application.auth.command.AuthenticateCommand;
import com.empresa.user.application.port.in.auth.AuthenticateUserUseCase;
import com.empresa.user.application.port.in.user.AssignRolesUseCase;
import com.empresa.user.application.port.in.user.CreateUserUseCase;
import com.empresa.user.application.user.command.AssignRolesCommand;
import com.empresa.user.application.user.command.CreateUserCommand;
import com.empresa.user.domain.model.Email;
import com.empresa.user.infrastructure.rest.api.AuthApi;
import com.empresa.user.infrastructure.rest.model.LoginRequest;
import com.empresa.user.infrastructure.rest.model.LoginResponse;
import com.empresa.user.infrastructure.rest.model.RefreshRequest;
import com.empresa.user.infrastructure.rest.model.RegisterRequest;
import com.empresa.user.infrastructure.security.JwtTokenAdapter;
import com.empresa.user.infrastructure.security.RefreshTokenService;
import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;
import java.util.Set;

@RestController
@RequiredArgsConstructor
public class AuthController implements AuthApi {
    private static final String ROLES_CLAIM = "roles";
    private static final String DEFAULT_ROLE = "ROLE_USER";
    private final AuthenticateUserUseCase authenticateUserUseCase;
    private final CreateUserUseCase createUserUseCase;
    private final AssignRolesUseCase assignRolesUseCase;
    private final RefreshTokenService refreshTokenService;
    private final JwtTokenAdapter jwtTokenAdapter;

    @Override
    public ResponseEntity<LoginResponse> login(LoginRequest loginRequest) {
        String accessToken = authenticateUserUseCase.execute(
                new AuthenticateCommand(loginRequest.getEmail(), loginRequest.getPassword()));
        Claims claims = refreshTokenService.parseClaims(accessToken);
        List<String> roles = claims.get(ROLES_CLAIM, List.class);
        return ResponseEntity.ok(buildResponse(accessToken,
                refreshTokenService.generate(claims.getSubject(), claims.get("email", String.class), roles)));
    }

    @Override
    public ResponseEntity<LoginResponse> register(RegisterRequest registerRequest) {
        var createdUser = createUserUseCase.execute(new CreateUserCommand(
                registerRequest.getFirstName(), registerRequest.getLastName(),
                new Email(registerRequest.getEmail()), null, registerRequest.getPassword()));
        assignRolesUseCase.execute(new AssignRolesCommand(createdUser.id().value().toString(), Set.of(DEFAULT_ROLE)));
        String accessToken = authenticateUserUseCase.execute(
                new AuthenticateCommand(registerRequest.getEmail(), registerRequest.getPassword()));
        Claims claims = refreshTokenService.parseClaims(accessToken);
        List<String> roles = claims.get(ROLES_CLAIM, List.class);
        return ResponseEntity.status(HttpStatus.CREATED).body(buildResponse(accessToken,
                refreshTokenService.generate(claims.getSubject(), claims.get("email", String.class), roles)));
    }

    @Override
    public ResponseEntity<LoginResponse> refresh(RefreshRequest refreshRequest) {
        Claims claims = refreshTokenService.validateAndGetClaims(refreshRequest.getRefreshToken());
        List<String> roles = claims.get(ROLES_CLAIM, List.class);
        String newAccessToken = jwtTokenAdapter.generateFromClaims(
                claims.getSubject(), claims.get("email", String.class), roles);
        return ResponseEntity.ok(buildResponse(newAccessToken,
                refreshTokenService.generate(claims.getSubject(), claims.get("email", String.class), roles)));
    }

    private LoginResponse buildResponse(String accessToken, String refreshToken) {
        var response = new LoginResponse();
        response.setToken(accessToken);
        response.setRefreshToken(refreshToken);
        return response;
    }
}
