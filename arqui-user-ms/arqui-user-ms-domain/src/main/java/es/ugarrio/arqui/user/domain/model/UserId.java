package es.ugarrio.arqui.user.domain.model;

import com.github.f4b6a3.uuid.UuidCreator;
import java.util.Objects;
import java.util.UUID;

public record UserId(UUID value) {
    public UserId {
        Objects.requireNonNull(value, "UserId cannot be null");
    }

    public static UserId generate() {
        // UUID v7 - Ordenable por fecha

        /*
         * El estándar UUIDv7 es ideal para bases de datos
         * porque combina un timestamp (en los primeros 48 bits)
         * con aleatoriedad
         */
        return new UserId(UuidCreator.getTimeOrderedEpoch());
    }

    public static UserId of(String value) {
        return new UserId(UUID.fromString(value));
    }
}
