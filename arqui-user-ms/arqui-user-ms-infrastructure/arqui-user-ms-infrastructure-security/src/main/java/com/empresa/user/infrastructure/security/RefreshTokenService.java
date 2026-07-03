package com.empresa.user.infrastructure.security;

import com.empresa.user.domain.exception.InvalidRefreshTokenException;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.util.Date;
import java.util.List;

@Component
public class RefreshTokenService {
    private static final String TOKEN_TYPE_CLAIM = "type";
    private static final String TOKEN_TYPE_REFRESH = "refresh";
    private static final String ROLES_CLAIM = "roles";
    private final JwtTokenAdapter jwtTokenAdapter;
    private final long refreshExpirationMs;

    public RefreshTokenService(JwtTokenAdapter jwtTokenAdapter,
                               @Value("${jwt.refresh-expiration-ms:604800000}") long refreshExpirationMs) {
        this.jwtTokenAdapter = jwtTokenAdapter;
        this.refreshExpirationMs = refreshExpirationMs;
    }

    public String generate(String subject, String email, List<String> roles) {
        Date now = new Date();
        return Jwts.builder().subject(subject).claim("email", email).claim(ROLES_CLAIM, roles)
                .claim(TOKEN_TYPE_CLAIM, TOKEN_TYPE_REFRESH)
                .issuedAt(now).expiration(new Date(now.getTime() + refreshExpirationMs))
                .signWith(jwtTokenAdapter.signingKey()).compact();
    }

    public Claims parseClaims(String token) {
        try {
            return Jwts.parser().verifyWith(jwtTokenAdapter.signingKey()).build()
                    .parseSignedClaims(token).getPayload();
        } catch (JwtException ex) {
            throw new InvalidRefreshTokenException("Cannot parse token: " + ex.getMessage());
        }
    }

    public Claims validateAndGetClaims(String token) {
        try {
            Claims claims = Jwts.parser().verifyWith(jwtTokenAdapter.signingKey()).build()
                    .parseSignedClaims(token).getPayload();
            if (!TOKEN_TYPE_REFRESH.equals(claims.get(TOKEN_TYPE_CLAIM, String.class)))
                throw new InvalidRefreshTokenException("Token is not a refresh token");
            return claims;
        } catch (JwtException ex) {
            throw new InvalidRefreshTokenException("Invalid or expired refresh token: " + ex.getMessage());
        }
    }
}
