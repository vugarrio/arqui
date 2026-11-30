package es.ugarrio.arqui.user.infrastructure.security;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.GeneralSecurityException;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/**
 * Fuente única del par de claves RSA con el que user-ms firma los JWT (RS256).
 * La clave pública se publica en /.well-known/jwks.json para que el resto de
 * micros validen tokens sin poder emitirlos (a diferencia del HMAC compartido).
 *
 * Sin PEMs configurados se autogenera un par al arrancar: válido solo para
 * desarrollo local, porque los tokens dejan de valer en cada reinicio.
 */
@Component
@Slf4j
public class RsaKeyProvider {

    private final RSAPrivateKey privateKey;
    private final RSAPublicKey publicKey;
    private final String keyId;

    public RsaKeyProvider(@Value("${jwt.rsa.private-key-pem:}") String privateKeyPem,
                          @Value("${jwt.rsa.public-key-pem:}") String publicKeyPem) {
        if (privateKeyPem.isBlank() || publicKeyPem.isBlank()) {
            KeyPair pair = generateKeyPair();
            this.privateKey = (RSAPrivateKey) pair.getPrivate();
            this.publicKey = (RSAPublicKey) pair.getPublic();
            log.warn("jwt.rsa.*-pem sin configurar: par RSA autogenerado (solo dev; "
                    + "los tokens emitidos dejan de ser válidos al reiniciar)");
        } else {
            this.privateKey = parsePrivateKey(privateKeyPem);
            this.publicKey = parsePublicKey(publicKeyPem);
        }
        this.keyId = fingerprint(this.publicKey);
    }

    public RSAPrivateKey privateKey() { return privateKey; }

    public RSAPublicKey publicKey() { return publicKey; }

    public String keyId() { return keyId; }

    private static KeyPair generateKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Cannot generate RSA key pair", e);
        }
    }

    private static RSAPrivateKey parsePrivateKey(String pem) {
        try {
            byte[] der = decodePem(pem, "PRIVATE KEY");
            return (RSAPrivateKey) KeyFactory.getInstance("RSA")
                    .generatePrivate(new PKCS8EncodedKeySpec(der));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Invalid jwt.rsa.private-key-pem (se espera PKCS#8)", e);
        }
    }

    private static RSAPublicKey parsePublicKey(String pem) {
        try {
            byte[] der = decodePem(pem, "PUBLIC KEY");
            return (RSAPublicKey) KeyFactory.getInstance("RSA")
                    .generatePublic(new X509EncodedKeySpec(der));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Invalid jwt.rsa.public-key-pem (se espera X.509/SPKI)", e);
        }
    }

    private static byte[] decodePem(String pem, String type) {
        String base64 = pem
                .replace("-----BEGIN " + type + "-----", "")
                .replace("-----END " + type + "-----", "")
                .replaceAll("\\s", "");
        return Base64.getDecoder().decode(base64);
    }

    private static String fingerprint(RSAPublicKey key) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(key.getEncoded());
            return Base64.getUrlEncoder().withoutPadding().encodeToString(digest).substring(0, 16);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Cannot compute key id", e);
        }
    }
}
