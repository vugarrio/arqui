package es.ugarrio.arqui.user.domain.model;

import java.util.Objects;

/**
 * Domain entity representing a security role (e.g., ROLE_ADMIN, ROLE_USER).
 * Roles are persisted; they are NOT an enum so they can be managed at runtime.
 */
public record Role(RoleId id, String name) {
    public Role {
        Objects.requireNonNull(id, "Role ID cannot be null");
        Objects.requireNonNull(name, "Role name cannot be null");
        if (name.isBlank()) throw new es.ugarrio.arqui.user.domain.exception.DomainException("Role name cannot be blank");
    }

    public static Role create(String name) {
        return new Role(RoleId.generate(), name);
    }
}
