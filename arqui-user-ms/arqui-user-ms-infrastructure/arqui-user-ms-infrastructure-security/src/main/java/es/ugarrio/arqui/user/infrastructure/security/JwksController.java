package es.ugarrio.arqui.user.infrastructure.security;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigInteger;
import java.security.interfaces.RSAPublicKey;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * Publica la clave pública RSA en formato JWKS (RFC 7517) para que los demás
 * micros validen los JWT como resource servers estándar (jwk-set-uri).
 *
 * Endpoint técnico de infraestructura (como actuator): queda fuera del
 * contrato OpenAPI de negocio deliberadamente.
 */
@RestController
public class JwksController {

    private final RsaKeyProvider keyProvider;

    public JwksController(RsaKeyProvider keyProvider) {
        this.keyProvider = keyProvider;
    }

    @GetMapping(path = "/.well-known/jwks.json", produces = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> jwks() {
        RSAPublicKey key = keyProvider.publicKey();
        Base64.Encoder base64Url = Base64.getUrlEncoder().withoutPadding();
        return Map.of("keys", List.of(Map.of(
                "kty", "RSA",
                "use", "sig",
                "alg", "RS256",
                "kid", keyProvider.keyId(),
                "n", base64Url.encodeToString(unsignedBytes(key.getModulus())),
                "e", base64Url.encodeToString(unsignedBytes(key.getPublicExponent())))));
    }

    /** BigInteger.toByteArray() antepone un byte 0 de signo; JWK exige el valor sin signo. */
    private static byte[] unsignedBytes(BigInteger value) {
        byte[] bytes = value.toByteArray();
        return bytes.length > 1 && bytes[0] == 0 ? Arrays.copyOfRange(bytes, 1, bytes.length) : bytes;
    }
}
