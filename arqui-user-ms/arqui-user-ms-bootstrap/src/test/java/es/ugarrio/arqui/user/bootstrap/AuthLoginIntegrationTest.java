package es.ugarrio.arqui.user.bootstrap;

import es.ugarrio.arqui.user.application.port.out.security.PasswordEncoderPort;
import es.ugarrio.arqui.user.infrastructure.persistence.repository.JpaRoleRepository;
import es.ugarrio.arqui.user.infrastructure.persistence.repository.JpaUserRepository;
import es.ugarrio.arqui.user.infrastructure.persistence.entity.RoleJpaEntity;
import es.ugarrio.arqui.user.domain.model.UserStatus;
import es.ugarrio.arqui.user.infrastructure.persistence.entity.UserJpaEntity;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigInteger;
import java.security.KeyFactory;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.RSAPublicKeySpec;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AuthLoginIntegrationTest {

    private static final UUID ADMIN_ROLE_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID ADMIN_USER_ID = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    private static final String ADMIN_EMAIL = "admin@empresa.com";
    private static final String ADMIN_PASSWORD = "Admin1234!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JpaUserRepository jpaUserRepository;

    @Autowired
    private JpaRoleRepository jpaRoleRepository;

    @Autowired
    private PasswordEncoderPort passwordEncoderPort;

    @BeforeEach
    void setUp() {
        jpaUserRepository.deleteAll();
        jpaRoleRepository.deleteAll();

        RoleJpaEntity adminRole = new RoleJpaEntity(ADMIN_ROLE_ID, "ROLE_ADMIN");
        jpaRoleRepository.save(adminRole);

        UserJpaEntity adminUser = new UserJpaEntity();
        adminUser.setId(ADMIN_USER_ID);
        adminUser.setFirstName("Admin");
        adminUser.setLastName("Sistema");
        adminUser.setEmail(ADMIN_EMAIL);
        adminUser.setAddressStreet("Calle Ficticia 1");
        adminUser.setAddressCity("Madrid");
        adminUser.setAddressZipCode("28001");
        adminUser.setAddressCountry("España");
        adminUser.setPasswordHash(passwordEncoderPort.encode(ADMIN_PASSWORD));
        adminUser.setStatus(UserStatus.ACTIVE);
        adminUser.setRoles(Set.of(adminRole));
        jpaUserRepository.save(adminUser);
    }

    @Test
    void loginShouldReturnJwtWithRolesClaimAndAllowAccessToProtectedEndpoint() throws Exception {
        String loginPayload = objectMapper.writeValueAsString(new LoginBody(ADMIN_EMAIL, ADMIN_PASSWORD));

        String responseBody = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginPayload))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isString())
                .andReturn()
                .getResponse()
                .getContentAsString();

        JsonNode json = objectMapper.readTree(responseBody);
        String token = json.get("token").asText();

        // Verifica el token igual que lo hará cualquier otro micro: contra el JWKS publicado
        Claims claims = Jwts.parser()
                .verifyWith(fetchPublicKeyFromJwks())
                .build()
                .parseSignedClaims(token)
                .getPayload();

        Object rawRoles = claims.get("roles");
        assertThat(rawRoles).isInstanceOf(List.class);
        List<String> roles = ((List<?>) rawRoles).stream()
                .map(String::valueOf)
                .toList();

        assertThat(claims.getSubject()).isEqualTo(ADMIN_USER_ID.toString());
        assertThat(claims.get("email", String.class)).isEqualTo(ADMIN_EMAIL);
        assertThat(roles).contains("ROLE_ADMIN");

        mockMvc.perform(get("/users/{id}", ADMIN_USER_ID)
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(ADMIN_USER_ID.toString()))
                .andExpect(jsonPath("$.email").value(ADMIN_EMAIL))
                .andExpect(jsonPath("$.roles[0]").value("ROLE_ADMIN"));
    }

    private RSAPublicKey fetchPublicKeyFromJwks() throws Exception {
        String jwksBody = mockMvc.perform(get("/.well-known/jwks.json"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();

        JsonNode jwk = objectMapper.readTree(jwksBody).get("keys").get(0);
        assertThat(jwk.get("kty").asText()).isEqualTo("RSA");
        assertThat(jwk.get("alg").asText()).isEqualTo("RS256");

        BigInteger modulus = new BigInteger(1, Base64.getUrlDecoder().decode(jwk.get("n").asText()));
        BigInteger exponent = new BigInteger(1, Base64.getUrlDecoder().decode(jwk.get("e").asText()));
        return (RSAPublicKey) KeyFactory.getInstance("RSA")
                .generatePublic(new RSAPublicKeySpec(modulus, exponent));
    }

    private record LoginBody(String email, String password) {}
}
