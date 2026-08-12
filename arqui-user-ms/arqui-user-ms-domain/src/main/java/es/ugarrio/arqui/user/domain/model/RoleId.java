package es.ugarrio.arqui.user.domain.model;

import com.github.f4b6a3.uuid.UuidCreator;
import java.util.Objects;
import java.util.UUID;

public record RoleId(UUID value) {
    public RoleId {
        Objects.requireNonNull(value, "RoleId cannot be null");
    }

    public static RoleId generate() {
        // UUID v7 - Ordenable por fecha
        return new RoleId(UuidCreator.getTimeOrderedEpoch());
    }

    public static RoleId of(String uuid) {
        return new RoleId(UUID.fromString(uuid));
    }
}
