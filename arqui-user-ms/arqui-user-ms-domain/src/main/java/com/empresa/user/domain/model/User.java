package com.empresa.user.domain.model;

import com.empresa.user.domain.exception.DomainException;
import java.util.Collections;
import java.util.Objects;
import java.util.Set;

public record User(
        UserId id,
        String firstName,
        String lastName,
        Email email,
        Address address,
        String passwordHash,
        Set<Role> roles,
        UserStatus status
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

    public static User create(String firstName, String lastName, Email email,
                              Address address, String passwordHash) {
        return new User(UserId.generate(), firstName, lastName, email,
                address, passwordHash, Collections.emptySet(), UserStatus.ACTIVE);
    }

    public User updateDetails(String newFirstName, String newLastName, Address newAddress) {
        return new User(this.id, newFirstName, newLastName, this.email,
                newAddress, this.passwordHash, this.roles, this.status);
    }

    public User withEmail(Email newEmail) {
        Objects.requireNonNull(newEmail, "Email cannot be null");
        return new User(this.id, this.firstName, this.lastName, newEmail,
                this.address, this.passwordHash, this.roles, this.status);
    }

    public User withRoles(Set<Role> newRoles) {
        return new User(this.id, this.firstName, this.lastName, this.email,
                this.address, this.passwordHash, newRoles, this.status);
    }

    public User withStatus(UserStatus newStatus) {
        Objects.requireNonNull(newStatus, "Status cannot be null");
        return new User(this.id, this.firstName, this.lastName, this.email,
                this.address, this.passwordHash, this.roles, newStatus);
    }
}
