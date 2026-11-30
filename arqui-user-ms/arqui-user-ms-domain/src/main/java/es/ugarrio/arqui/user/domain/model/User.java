package es.ugarrio.arqui.user.domain.model;

import es.ugarrio.arqui.user.domain.exception.DomainException;
import java.util.Collections;
import java.util.Objects;
import java.util.Set;

/**
 * Agregado de usuario. {@code version} es el token de concurrencia optimista: NO es lógica de
 * negocio, el agregado solo lo transporta desde que se carga hasta que se guarda. Va aquí y no
 * solo en la entidad JPA porque el adapter construye la entidad detached a partir de este record:
 * si la versión no viajara con el agregado habría que releerla de BD antes de guardar, y eso anula
 * la detección de conflictos (architecture.md § Optimistic locking por micro).
 */
public record User(
        UserId id,
        String firstName,
        String lastName,
        Email email,
        Address address,
        String passwordHash,
        Set<Role> roles,
        UserStatus status,
        long version
) {
    public User {
        Objects.requireNonNull(id, "User ID cannot be null");
        Objects.requireNonNull(firstName, "First Name cannot be null");
        Objects.requireNonNull(lastName, "Last Name cannot be null");
        Objects.requireNonNull(email, "Email cannot be null");
        // address es nullable: el registro público no requiere dirección.
        // Se puede completar posteriormente mediante PUT /users/{id}.
        Objects.requireNonNull(passwordHash, "Password hash cannot be null");
        Objects.requireNonNull(status, "Status cannot be null");
        if (firstName.isBlank() || lastName.isBlank()) {
            throw new DomainException("Name fields cannot be blank");
        }
        roles = roles != null ? Collections.unmodifiableSet(roles) : Collections.emptySet();
    }

    /** Alta: version 0, aún sin fila en base de datos. */
    public static User create(String firstName, String lastName, Email email,
                              Address address, String passwordHash) {
        return new User(UserId.generate(), firstName, lastName, email,
                address, passwordHash, Collections.emptySet(), UserStatus.ACTIVE, 0L);
    }

    // Las mutaciones PRESERVAN la versión leída: es la que el UPDATE comparará contra la fila.

    public User updateDetails(String newFirstName, String newLastName, Address newAddress) {
        return new User(this.id, newFirstName, newLastName, this.email,
                newAddress, this.passwordHash, this.roles, this.status, this.version);
    }

    public User withEmail(Email newEmail) {
        Objects.requireNonNull(newEmail, "Email cannot be null");
        return new User(this.id, this.firstName, this.lastName, newEmail,
                this.address, this.passwordHash, this.roles, this.status, this.version);
    }

    public User withRoles(Set<Role> newRoles) {
        return new User(this.id, this.firstName, this.lastName, this.email,
                this.address, this.passwordHash, newRoles, this.status, this.version);
    }

    public User withStatus(UserStatus newStatus) {
        Objects.requireNonNull(newStatus, "Status cannot be null");
        return new User(this.id, this.firstName, this.lastName, this.email,
                this.address, this.passwordHash, this.roles, newStatus, this.version);
    }
}
