# JWT Authentication with Roles — Implementation Plan

> **For agentic workers:** REQUIRED: Use superpowers:subagent-driven-development (if subagents available) or superpowers:executing-plans to implement this plan. Steps use checkbox (`- [ ]`) syntax for tracking.

> **Update 2026-03-17:** This plan predates the package refactor that separated ports, commands, and use-case implementations by feature. When a snippet below references an old path, use this current mapping instead:
> - `application/port/in/AuthenticateUserUseCase.java` → `application/port/in/auth/AuthenticateUserUseCase.java`
> - `application/port/in/CreateUserUseCase.java` → `application/port/in/user/CreateUserUseCase.java`
> - `application/port/in/*Command.java` → `application/<feature>/command/*Command.java`
> - `application/usecase/*.java` → `application/<feature>/usecase/*.java`
> - `application/port/out/UserRepository.java` → `application/port/out/persistence/UserRepository.java`
> - `application/port/out/RoleRepository.java` → `application/port/out/persistence/RoleRepository.java`
> - `application/port/out/PasswordEncoderPort.java` → `application/port/out/security/PasswordEncoderPort.java`
> - `application/port/out/TokenGenerator.java` → `application/port/out/security/TokenGenerator.java`

**Goal:** Add JWT-based login with Role support to the existing `arqui-user-ms` hexagonal microservice, without leaking infrastructure concerns into the domain or application layers.

**Architecture:** Follows strict hexagonal architecture — domain and application layers are pure Java (no Spring, no JJWT). Spring Security and JJWT live exclusively in the infrastructure module. A new `TokenGenerator` output port in the application layer decouples token logic from the use case.

**Tech Stack:** Java 21, Spring Boot 3.5.11, Spring Security 6, JJWT 0.12.6, PostgreSQL, MapStruct, Lombok, Maven multi-module.

---

## Context: Existing Codebase

### Module layout
```
arqui-user-ms/
  arqui-user-ms-domain/           ← pure Java, no Spring
  arqui-user-ms-application/      ← use cases, no Spring annotations
  arqui-user-ms-infrastructure/   ← Spring Boot, JPA, Web, Security (NEW)
  arqui-user-ms-boot/             ← Spring Boot entry point
```

### Key existing files
- `domain/model/User.java` — record with `UserId id, String firstName, String lastName, Email email, Address address`
- `application/port/out/persistence/UserRepository.java` — `save()`, `findById()`, `deleteById()`
- `infrastructure/adapter/out/persistence/UserJpaEntity.java` — flat JPA entity with `UUID id, firstName, lastName, email, addressStreet, addressCity, addressZipCode, addressCountry`
- `infrastructure/adapter/out/persistence/UserPersistenceMapper.java` — MapStruct mapper, domain ↔ JPA
- `infrastructure/adapter/out/persistence/UserPersistenceAdapter.java` — implements `UserRepository`
- `infrastructure/config/BeanConfiguration.java` — wires use-case beans manually (no `@Service` in application layer)
- `application/user/command/CreateUserCommand.java` — record with `firstName, lastName, Email email, Address address`
- `application/user/usecase/CreateUserUseCaseImpl.java` — calls `User.create(...)` and `userRepository.save(...)`

### Conventions
- Application layer uses `@RequiredArgsConstructor` (Lombok) but NO `@Service`/`@Transactional` — beans are wired manually in `BeanConfiguration`
- Domain value objects: `Email` (wraps `String value`), `Address` (record), `UserId` (wraps `UUID value`)
- MapStruct mappers use `@Named` qualifiers for VO unwrapping
- Package root: `com.empresa.user`

---

## Chunk 1: Domain Layer — Role + Password

### Task 1: `RoleId` and `Role` value objects in Domain

**Files:**
- Create: `arqui-user-ms-domain/src/main/java/com/empresa/user/domain/model/RoleId.java`
- Create: `arqui-user-ms-domain/src/main/java/com/empresa/user/domain/model/Role.java`

- [ ] **Step 1: Create `RoleId.java`**

```java
package com.empresa.user.domain.model;

import java.util.Objects;
import java.util.UUID;

public record RoleId(UUID value) {
    public RoleId {
        Objects.requireNonNull(value, "RoleId cannot be null");
    }

    public static RoleId generate() {
        return new RoleId(UUID.randomUUID());
    }

    public static RoleId of(String uuid) {
        return new RoleId(UUID.fromString(uuid));
    }
}
```

- [ ] **Step 2: Create `Role.java`**

```java
package com.empresa.user.domain.model;

import java.util.Objects;

/**
 * Domain entity representing a security role (e.g., ROLE_ADMIN, ROLE_USER).
 * Roles are persisted; they are NOT an enum so they can be managed at runtime.
 */
public record Role(RoleId id, String name) {
    public Role {
        Objects.requireNonNull(id, "Role ID cannot be null");
        Objects.requireNonNull(name, "Role name cannot be null");
        if (name.isBlank()) throw new com.empresa.user.domain.exception.DomainException("Role name cannot be blank");
    }

    public static Role create(String name) {
        return new Role(RoleId.generate(), name);
    }
}
```

- [ ] **Step 3: Commit**
```bash
git add arqui-user-ms-domain/src/main/java/com/empresa/user/domain/model/RoleId.java
git add arqui-user-ms-domain/src/main/java/com/empresa/user/domain/model/Role.java
git commit -m "feat(domain): add RoleId and Role value objects"
```

---

### Task 2: Extend `User` domain model with `passwordHash` and `roles`

**Files:**
- Modify: `arqui-user-ms-domain/src/main/java/com/empresa/user/domain/model/User.java`

The `User` record must be extended:
- Add `String passwordHash` — BCrypt hash, never plaintext. NEVER exposed in API responses.
- Add `Set<Role> roles` — immutable set.
- Update factory method `User.create(...)` to accept `passwordHash`.
- Keep existing `updateDetails(...)` — roles and password are NOT changed by it.

- [ ] **Step 1: Replace `User.java` entirely**

```java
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
        Set<Role> roles
) {
    public User {
        Objects.requireNonNull(id, "User ID cannot be null");
        Objects.requireNonNull(firstName, "First Name cannot be null");
        Objects.requireNonNull(lastName, "Last Name cannot be null");
        Objects.requireNonNull(email, "Email cannot be null");
        Objects.requireNonNull(address, "Address cannot be null");
        Objects.requireNonNull(passwordHash, "Password hash cannot be null");
        if (firstName.isBlank() || lastName.isBlank()) {
            throw new DomainException("Name fields cannot be blank");
        }
        roles = roles != null ? Collections.unmodifiableSet(roles) : Collections.emptySet();
    }

    public static User create(String firstName, String lastName, Email email,
                              Address address, String passwordHash) {
        return new User(UserId.generate(), firstName, lastName, email,
                address, passwordHash, Collections.emptySet());
    }

    public User updateDetails(String newFirstName, String newLastName, Address newAddress) {
        return new User(this.id, newFirstName, newLastName, this.email,
                newAddress, this.passwordHash, this.roles);
    }

    public User withRoles(Set<Role> newRoles) {
        return new User(this.id, this.firstName, this.lastName, this.email,
                this.address, this.passwordHash, newRoles);
    }
}
```

- [ ] **Step 2: Commit**
```bash
git add arqui-user-ms-domain/src/main/java/com/empresa/user/domain/model/User.java
git commit -m "feat(domain): extend User with passwordHash and roles"
```

---

### Task 3: Add `RoleRepository` port and `InvalidCredentialsException` in Domain

**Files:**
- Create: `arqui-user-ms-domain/src/main/java/com/empresa/user/domain/port/out/RoleRepository.java`
- Create: `arqui-user-ms-domain/src/main/java/com/empresa/user/domain/exception/InvalidCredentialsException.java`
- Modify: `arqui-user-ms-domain/src/main/java/com/empresa/user/domain/port/out/UserRepository.java` — add `findByEmail()`

- [ ] **Step 1: Create `RoleRepository.java`**

```java
package com.empresa.user.domain.port.out;

import com.empresa.user.domain.model.Role;
import java.util.Optional;

public interface RoleRepository {
    Optional<Role> findByName(String name);
    Role save(Role role);
}
```

- [ ] **Step 2: Add `findByEmail` to `UserRepository.java`**

Replace the existing file:
```java
package com.empresa.user.domain.port.out;

import com.empresa.user.domain.model.User;
import com.empresa.user.domain.model.UserId;
import java.util.Optional;

public interface UserRepository {
    User save(User user);
    Optional<User> findById(UserId id);
    Optional<User> findByEmail(String email);
    void deleteById(UserId id);
}
```

- [ ] **Step 3: Create `InvalidCredentialsException.java`**

```java
package com.empresa.user.domain.exception;

public class InvalidCredentialsException extends DomainException {
    public InvalidCredentialsException() {
        super("Invalid email or password");
    }
}
```

- [ ] **Step 4: Commit**
```bash
git add arqui-user-ms-domain/src/main/java/com/empresa/user/domain/port/out/RoleRepository.java
git add arqui-user-ms-domain/src/main/java/com/empresa/user/domain/port/out/UserRepository.java
git add arqui-user-ms-domain/src/main/java/com/empresa/user/domain/exception/InvalidCredentialsException.java
git commit -m "feat(domain): add RoleRepository port, findByEmail, InvalidCredentialsException"
```

---

## Chunk 2: Application Layer — Auth Use Case + Ports

### Task 4: `TokenGenerator` output port + `PasswordEncoder` output port

These are output ports: application layer defines the contract; infrastructure implements it.

**Files:**
- Create: `arqui-user-ms-application/src/main/java/com/empresa/user/application/port/out/security/TokenGenerator.java`
- Create: `arqui-user-ms-application/src/main/java/com/empresa/user/application/port/out/security/PasswordEncoderPort.java`

- [ ] **Step 1: Create `TokenGenerator.java`**

```java
package com.empresa.user.application.port.out.security;

import com.empresa.user.domain.model.User;

/**
 * Output port for JWT generation.
 * The application layer uses this contract; infrastructure provides the implementation.
 */
public interface TokenGenerator {
    String generate(User user);
}
```

- [ ] **Step 2: Create `PasswordEncoderPort.java`**

```java
package com.empresa.user.application.port.out.security;

/**
 * Output port for password encoding and verification.
 * Decouples BCrypt (infrastructure) from domain/application logic.
 */
public interface PasswordEncoderPort {
    String encode(String rawPassword);
    boolean matches(String rawPassword, String encodedPassword);
}
```

- [ ] **Step 3: Commit**
```bash
git add arqui-user-ms-application/src/main/java/com/empresa/user/application/port/out/security/TokenGenerator.java
git add arqui-user-ms-application/src/main/java/com/empresa/user/application/port/out/security/PasswordEncoderPort.java
git commit -m "feat(application): add TokenGenerator and PasswordEncoderPort output ports"
```

---

### Task 5: `AuthenticateUserUseCase` + `AuthenticateCommand`

**Files:**
- Create: `arqui-user-ms-application/src/main/java/com/empresa/user/application/auth/command/AuthenticateCommand.java`
- Create: `arqui-user-ms-application/src/main/java/com/empresa/user/application/port/in/auth/AuthenticateUserUseCase.java`
- Create: `arqui-user-ms-application/src/main/java/com/empresa/user/application/auth/usecase/AuthenticateUserUseCaseImpl.java`

- [ ] **Step 1: Create `AuthenticateCommand.java`**

```java
package com.empresa.user.application.auth.command;

public record AuthenticateCommand(String email, String rawPassword) {
}
```

- [ ] **Step 2: Create `AuthenticateUserUseCase.java`**

```java
package com.empresa.user.application.port.in.auth;

import com.empresa.user.application.auth.command.AuthenticateCommand;

public interface AuthenticateUserUseCase {
    /** Returns a signed JWT token string. */
    String execute(AuthenticateCommand command);
}
```

- [ ] **Step 3: Create `AuthenticateUserUseCaseImpl.java`**

```java
package com.empresa.user.application.auth.usecase;

import com.empresa.user.application.auth.command.AuthenticateCommand;
import com.empresa.user.application.port.in.auth.AuthenticateUserUseCase;
import com.empresa.user.application.port.out.persistence.UserRepository;
import com.empresa.user.application.port.out.security.PasswordEncoderPort;
import com.empresa.user.application.port.out.security.TokenGenerator;
import com.empresa.user.domain.exception.InvalidCredentialsException;
import lombok.RequiredArgsConstructor;

// No @Service — Spring bean configured manually in BeanConfiguration
@RequiredArgsConstructor
public class AuthenticateUserUseCaseImpl implements AuthenticateUserUseCase {

    private final UserRepository userRepository;
    private final PasswordEncoderPort passwordEncoder;
    private final TokenGenerator tokenGenerator;

    @Override
    public String execute(AuthenticateCommand command) {
        var user = userRepository.findByEmail(command.email())
                .orElseThrow(InvalidCredentialsException::new); // don't leak "user not found"

        if (!passwordEncoder.matches(command.rawPassword(), user.passwordHash())) {
            throw new InvalidCredentialsException();
        }

        return tokenGenerator.generate(user);
    }
}
```

- [ ] **Step 4: Commit**
```bash
git add arqui-user-ms-application/src/main/java/com/empresa/user/application/auth/command/AuthenticateCommand.java
git add arqui-user-ms-application/src/main/java/com/empresa/user/application/port/in/auth/AuthenticateUserUseCase.java
git add arqui-user-ms-application/src/main/java/com/empresa/user/application/auth/usecase/AuthenticateUserUseCaseImpl.java
git commit -m "feat(application): add AuthenticateUserUseCase and implementation"
```

---

### Task 6: Update `CreateUserCommand` to include `rawPassword`

**Files:**
- Modify: `arqui-user-ms-application/src/main/java/com/empresa/user/application/user/command/CreateUserCommand.java`
- Modify: `arqui-user-ms-application/src/main/java/com/empresa/user/application/user/usecase/CreateUserUseCaseImpl.java`

- [ ] **Step 1: Update `CreateUserCommand.java`**

```java
package com.empresa.user.application.user.command;

import com.empresa.user.domain.model.Address;
import com.empresa.user.domain.model.Email;

public record CreateUserCommand(
        String firstName,
        String lastName,
        Email email,
        Address address,
        String rawPassword
) {
}
```

- [ ] **Step 2: Update `CreateUserUseCaseImpl.java`** to encode password before saving

```java
package com.empresa.user.application.user.usecase;

import com.empresa.user.application.port.in.user.CreateUserUseCase;
import com.empresa.user.application.port.out.persistence.UserRepository;
import com.empresa.user.application.port.out.security.PasswordEncoderPort;
import com.empresa.user.application.user.command.CreateUserCommand;
import com.empresa.user.domain.model.User;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public class CreateUserUseCaseImpl implements CreateUserUseCase {

    private final UserRepository userRepository;
    private final PasswordEncoderPort passwordEncoder;

    @Override
    public User execute(CreateUserCommand command) {
        String passwordHash = passwordEncoder.encode(command.rawPassword());
        var user = User.create(
                command.firstName(),
                command.lastName(),
                command.email(),
                command.address(),
                passwordHash
        );
        return userRepository.save(user);
    }
}
```

- [ ] **Step 3: Commit**
```bash
git add arqui-user-ms-application/src/main/java/com/empresa/user/application/user/command/CreateUserCommand.java
git add arqui-user-ms-application/src/main/java/com/empresa/user/application/user/usecase/CreateUserUseCaseImpl.java
git commit -m "feat(application): add rawPassword to CreateUserCommand, encode before save"
```

---

## Chunk 3: Infrastructure — Persistence (Role + User updates)

### Task 7: `RoleJpaEntity` + `JpaRoleRepository`

**Files:**
- Create: `arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/adapter/out/persistence/RoleJpaEntity.java`
- Create: `arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/adapter/out/persistence/JpaRoleRepository.java`

- [ ] **Step 1: Create `RoleJpaEntity.java`**

```java
package com.empresa.user.infrastructure.adapter.out.persistence;

import jakarta.persistence.*;
import lombok.*;

import java.util.UUID;

@Entity
@Table(name = "roles")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class RoleJpaEntity {

    @Id
    private UUID id;

    @Column(nullable = false, unique = true)
    private String name;
}
```

- [ ] **Step 2: Create `JpaRoleRepository.java`**

```java
package com.empresa.user.infrastructure.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface JpaRoleRepository extends JpaRepository<RoleJpaEntity, UUID> {
    Optional<RoleJpaEntity> findByName(String name);
}
```

- [ ] **Step 3: Commit**
```bash
git add arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/adapter/out/persistence/RoleJpaEntity.java
git add arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/adapter/out/persistence/JpaRoleRepository.java
git commit -m "feat(infra): add RoleJpaEntity and JpaRoleRepository"
```

---

### Task 8: Update `UserJpaEntity` with `passwordHash` + `@ManyToMany` roles

**Files:**
- Modify: `arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/adapter/out/persistence/UserJpaEntity.java`

- [ ] **Step 1: Replace `UserJpaEntity.java`**

```java
package com.empresa.user.infrastructure.adapter.out.persistence;

import jakarta.persistence.*;
import lombok.*;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "users")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class UserJpaEntity {

    @Id
    private UUID id;

    @Column(nullable = false)
    private String firstName;

    @Column(nullable = false)
    private String lastName;

    @Column(nullable = false, unique = true)
    private String email;

    @Column(nullable = false)
    private String addressStreet;

    @Column(nullable = false)
    private String addressCity;

    @Column(nullable = false)
    private String addressZipCode;

    @Column(nullable = false)
    private String addressCountry;

    @Column(nullable = false)
    private String passwordHash;

    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(
            name = "user_roles",
            joinColumns = @JoinColumn(name = "user_id"),
            inverseJoinColumns = @JoinColumn(name = "role_id")
    )
    private Set<RoleJpaEntity> roles = new HashSet<>();
}
```

- [ ] **Step 2: Commit**
```bash
git add arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/adapter/out/persistence/UserJpaEntity.java
git commit -m "feat(infra): add passwordHash and roles to UserJpaEntity"
```

---

### Task 9: Update `UserPersistenceMapper` for the new fields

**Files:**
- Modify: `arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/adapter/out/persistence/UserPersistenceMapper.java`

The mapper must handle `passwordHash` (direct field), and `roles` (Set<Role> ↔ Set<RoleJpaEntity>).

- [ ] **Step 1: Replace `UserPersistenceMapper.java`**

```java
package com.empresa.user.infrastructure.adapter.out.persistence;

import com.empresa.user.domain.model.*;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Mapper(componentModel = "spring")
public interface UserPersistenceMapper {

    @Mapping(target = "id", source = "id", qualifiedByName = "unwrapUserId")
    @Mapping(target = "email", source = "email", qualifiedByName = "unwrapEmail")
    @Mapping(target = "addressStreet", source = "address.street")
    @Mapping(target = "addressCity", source = "address.city")
    @Mapping(target = "addressZipCode", source = "address.zipCode")
    @Mapping(target = "addressCountry", source = "address.country")
    @Mapping(target = "passwordHash", source = "passwordHash")
    @Mapping(target = "roles", source = "roles", qualifiedByName = "rolesToEntities")
    UserJpaEntity toEntity(User user);

    @Mapping(target = "id", source = "id", qualifiedByName = "wrapUserId")
    @Mapping(target = "email", source = "email", qualifiedByName = "wrapEmail")
    @Mapping(target = "address.street", source = "addressStreet")
    @Mapping(target = "address.city", source = "addressCity")
    @Mapping(target = "address.zipCode", source = "addressZipCode")
    @Mapping(target = "address.country", source = "addressCountry")
    @Mapping(target = "passwordHash", source = "passwordHash")
    @Mapping(target = "roles", source = "roles", qualifiedByName = "entitiesToRoles")
    User toDomain(UserJpaEntity entity);

    // ─── Role mappings ─────────────────────────────────────────────────────────

    @Named("rolesToEntities")
    default Set<RoleJpaEntity> rolesToEntities(Set<Role> roles) {
        if (roles == null) return new java.util.HashSet<>();
        return roles.stream().map(this::roleToEntity).collect(Collectors.toSet());
    }

    @Named("entitiesToRoles")
    default Set<Role> entitiesToRoles(Set<RoleJpaEntity> entities) {
        if (entities == null) return new java.util.HashSet<>();
        return entities.stream().map(this::entityToRole).collect(Collectors.toSet());
    }

    default RoleJpaEntity roleToEntity(Role role) {
        return new RoleJpaEntity(role.id().value(), role.name());
    }

    default Role entityToRole(RoleJpaEntity entity) {
        return new Role(new RoleId(entity.getId()), entity.getName());
    }

    // ─── Value object mappings ──────────────────────────────────────────────────

    @Named("unwrapUserId")
    default UUID unwrapUserId(UserId id) {
        return id != null ? id.value() : null;
    }

    @Named("wrapUserId")
    default UserId wrapUserId(UUID id) {
        return id != null ? new UserId(id) : null;
    }

    @Named("unwrapEmail")
    default String unwrapEmail(Email email) {
        return email != null ? email.value() : null;
    }

    @Named("wrapEmail")
    default Email wrapEmail(String email) {
        return email != null ? new Email(email) : null;
    }
}
```

- [ ] **Step 2: Commit**
```bash
git add arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/adapter/out/persistence/UserPersistenceMapper.java
git commit -m "feat(infra): update UserPersistenceMapper for passwordHash and roles"
```

---

### Task 10: `RolePersistenceAdapter` + update `UserPersistenceAdapter` with `findByEmail`

**Files:**
- Create: `arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/adapter/out/persistence/RolePersistenceAdapter.java`
- Create: `arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/adapter/out/persistence/RolePersistenceMapper.java`
- Modify: `arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/adapter/out/persistence/UserPersistenceAdapter.java`
- Modify: `arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/adapter/out/persistence/JpaUserRepository.java`

- [ ] **Step 1: Create `RolePersistenceMapper.java`**

```java
package com.empresa.user.infrastructure.adapter.out.persistence;

import com.empresa.user.domain.model.Role;
import com.empresa.user.domain.model.RoleId;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

import java.util.UUID;

@Mapper(componentModel = "spring")
public interface RolePersistenceMapper {

    @Mapping(target = "id", source = "id", qualifiedByName = "unwrapRoleId")
    RoleJpaEntity toEntity(Role role);

    @Mapping(target = "id", source = "id", qualifiedByName = "wrapRoleId")
    Role toDomain(RoleJpaEntity entity);

    @org.mapstruct.Named("unwrapRoleId")
    default UUID unwrapRoleId(RoleId id) {
        return id != null ? id.value() : null;
    }

    @org.mapstruct.Named("wrapRoleId")
    default RoleId wrapRoleId(UUID id) {
        return id != null ? new RoleId(id) : null;
    }
}
```

- [ ] **Step 2: Create `RolePersistenceAdapter.java`**

```java
package com.empresa.user.infrastructure.adapter.out.persistence;

import com.empresa.user.domain.model.Role;
import com.empresa.user.domain.port.out.RoleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
@RequiredArgsConstructor
public class RolePersistenceAdapter implements RoleRepository {

    private final JpaRoleRepository jpaRoleRepository;
    private final RolePersistenceMapper mapper;

    @Override
    public Optional<Role> findByName(String name) {
        return jpaRoleRepository.findByName(name).map(mapper::toDomain);
    }

    @Override
    public Role save(Role role) {
        return mapper.toDomain(jpaRoleRepository.save(mapper.toEntity(role)));
    }
}
```

- [ ] **Step 3: Add `findByEmail` to `JpaUserRepository.java`**

```java
package com.empresa.user.infrastructure.adapter.out.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface JpaUserRepository extends JpaRepository<UserJpaEntity, UUID> {
    Optional<UserJpaEntity> findByEmail(String email);
}
```

- [ ] **Step 4: Update `UserPersistenceAdapter.java`** to implement `findByEmail`

```java
package com.empresa.user.infrastructure.adapter.out.persistence;

import com.empresa.user.application.port.out.persistence.UserRepository;
import com.empresa.user.domain.model.User;
import com.empresa.user.domain.model.UserId;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
@RequiredArgsConstructor
public class UserPersistenceAdapter implements UserRepository {

    private final JpaUserRepository jpaUserRepository;
    private final UserPersistenceMapper mapper;

    @Override
    public User save(User user) {
        var entity = mapper.toEntity(user);
        var savedEntity = jpaUserRepository.save(entity);
        return mapper.toDomain(savedEntity);
    }

    @Override
    public Optional<User> findById(UserId id) {
        return jpaUserRepository.findById(id.value()).map(mapper::toDomain);
    }

    @Override
    public Optional<User> findByEmail(String email) {
        return jpaUserRepository.findByEmail(email).map(mapper::toDomain);
    }

    @Override
    public void deleteById(UserId id) {
        jpaUserRepository.deleteById(id.value());
    }
}
```

- [ ] **Step 5: Commit**
```bash
git add arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/adapter/out/persistence/
git commit -m "feat(infra): add RolePersistenceAdapter, RolePersistenceMapper, findByEmail"
```

---

## Chunk 4: Infrastructure — Security (JWT)

### Task 11: Add JJWT + Spring Security dependencies to `infrastructure/pom.xml`

**Files:**
- Modify: `arqui-user-ms-infrastructure/pom.xml`

- [ ] **Step 1: Add dependencies**

Inside the `<dependencies>` block, add:
```xml
<!-- Spring Security -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-security</artifactId>
</dependency>

<!-- JJWT 0.12.x -->
<dependency>
    <groupId>io.jsonwebtoken</groupId>
    <artifactId>jjwt-api</artifactId>
    <version>0.12.6</version>
</dependency>
<dependency>
    <groupId>io.jsonwebtoken</groupId>
    <artifactId>jjwt-impl</artifactId>
    <version>0.12.6</version>
    <scope>runtime</scope>
</dependency>
<dependency>
    <groupId>io.jsonwebtoken</groupId>
    <artifactId>jjwt-jackson</artifactId>
    <version>0.12.6</version>
    <scope>runtime</scope>
</dependency>
```

- [ ] **Step 2: Commit**
```bash
git add arqui-user-ms-infrastructure/pom.xml
git commit -m "feat(infra): add Spring Security and JJWT 0.12.6 dependencies"
```

---

### Task 12: `JwtTokenAdapter` — implements `TokenGenerator`

**Files:**
- Create: `arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/adapter/out/security/JwtTokenAdapter.java`

Key points:
- Signs tokens with HMAC-SHA256 using a Base64-encoded secret from `application.properties`
- Claims: `sub` = userId, `email`, `roles` (list of role names), `iat`, `exp` (1 day)
- Uses JJWT 0.12.x API: `Jwts.builder()...signWith(key).compact()`

- [ ] **Step 1: Create `JwtTokenAdapter.java`**

```java
package com.empresa.user.infrastructure.adapter.out.security;

import com.empresa.user.application.port.out.security.TokenGenerator;
import com.empresa.user.domain.model.User;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.List;

@Component
public class JwtTokenAdapter implements TokenGenerator {

    private final SecretKey signingKey;
    private final long expirationMs;

    public JwtTokenAdapter(
            @Value("${jwt.secret}") String secret,
            @Value("${jwt.expiration-ms:86400000}") long expirationMs) {
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = expirationMs;
    }

    @Override
    public String generate(User user) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + expirationMs);

        List<String> roles = user.roles().stream()
                .map(r -> r.name())
                .toList();

        return Jwts.builder()
                .subject(user.id().value().toString())
                .claim("email", user.email().value())
                .claim("roles", roles)
                .issuedAt(now)
                .expiration(expiry)
                .signWith(signingKey)
                .compact();
    }
}
```

- [ ] **Step 2: Commit**
```bash
git add arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/adapter/out/security/JwtTokenAdapter.java
git commit -m "feat(infra): implement JwtTokenAdapter using JJWT 0.12.x"
```

---

### Task 13: `BcryptPasswordEncoderAdapter` — implements `PasswordEncoderPort`

**Files:**
- Create: `arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/adapter/out/security/BcryptPasswordEncoderAdapter.java`

- [ ] **Step 1: Create `BcryptPasswordEncoderAdapter.java`**

```java
package com.empresa.user.infrastructure.adapter.out.security;

import com.empresa.user.application.port.out.security.PasswordEncoderPort;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class BcryptPasswordEncoderAdapter implements PasswordEncoderPort {

    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder();

    @Override
    public String encode(String rawPassword) {
        return bcrypt.encode(rawPassword);
    }

    @Override
    public boolean matches(String rawPassword, String encodedPassword) {
        return bcrypt.matches(rawPassword, encodedPassword);
    }
}
```

- [ ] **Step 2: Commit**
```bash
git add arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/adapter/out/security/BcryptPasswordEncoderAdapter.java
git commit -m "feat(infra): add BcryptPasswordEncoderAdapter"
```

---

### Task 14: `JwtAuthenticationFilter` — validates Bearer token on each request

**Files:**
- Create: `arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/adapter/in/rest/security/JwtAuthenticationFilter.java`

Key points:
- Extends `OncePerRequestFilter`
- Reads `Authorization: Bearer <token>` header
- Validates token with JJWT; if valid, populates `SecurityContextHolder`
- If invalid or missing, does nothing (Spring Security will return 401 downstream)

- [ ] **Step 1: Create `JwtAuthenticationFilter.java`**

```java
package com.empresa.user.infrastructure.adapter.in.rest.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.crypto.SecretKey;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final SecretKey signingKey;

    public JwtAuthenticationFilter(@Value("${jwt.secret}") String secret) {
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain)
            throws ServletException, IOException {

        String header = request.getHeader("Authorization");
        if (header == null || !header.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = header.substring(7);
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(signingKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();

            List<?> rawRoles = claims.get("roles", List.class);
            List<SimpleGrantedAuthority> authorities = rawRoles == null
                    ? List.of()
                    : rawRoles.stream()
                        .map(r -> new SimpleGrantedAuthority(r.toString()))
                        .toList();

            var auth = new UsernamePasswordAuthenticationToken(
                    claims.getSubject(), null, authorities);
            SecurityContextHolder.getContext().setAuthentication(auth);
        } catch (Exception e) {
            // Invalid token → clear context, Spring Security returns 401
            SecurityContextHolder.clearContext();
        }

        filterChain.doFilter(request, response);
    }
}
```

- [ ] **Step 2: Commit**
```bash
git add arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/adapter/in/rest/security/JwtAuthenticationFilter.java
git commit -m "feat(infra): add JwtAuthenticationFilter"
```

---

### Task 15: `AuthController` — POST /auth/login

**Files:**
- Create: `arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/adapter/in/rest/AuthController.java`

- [ ] **Step 1: Create `AuthController.java`**

```java
package com.empresa.user.infrastructure.adapter.in.rest;

import com.empresa.user.application.auth.command.AuthenticateCommand;
import com.empresa.user.application.port.in.auth.AuthenticateUserUseCase;
import com.empresa.user.infrastructure.adapter.in.rest.api.AuthApi;
import com.empresa.user.infrastructure.adapter.in.rest.model.LoginRequest;
import com.empresa.user.infrastructure.adapter.in.rest.model.LoginResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class AuthController implements AuthApi {

    private final AuthenticateUserUseCase authenticateUserUseCase;

    @Override
    public ResponseEntity<LoginResponse> login(LoginRequest loginRequest) {
        String token = authenticateUserUseCase.execute(
                new AuthenticateCommand(loginRequest.getEmail(), loginRequest.getPassword()));

        var response = new LoginResponse();
        response.setToken(token);
        return ResponseEntity.ok(response);
    }
}
```

- [ ] **Step 2: Update `GlobalExceptionHandler.java`** to handle `InvalidCredentialsException` (401):

In the existing `GlobalExceptionHandler`, add this handler:
```java
@ExceptionHandler(InvalidCredentialsException.class)
public ResponseEntity<ErrorResponse> handleInvalidCredentials(
        InvalidCredentialsException ex, HttpServletRequest request) {
    var error = new ErrorResponse(401, ex.getMessage(),
            java.time.OffsetDateTime.now());
    return ResponseEntity.status(401).body(error);
}
```
Note: `ErrorResponse` is the existing model generated by OpenAPI from `user-api.yaml`.

- [ ] **Step 3: Commit**
```bash
git add arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/adapter/in/rest/AuthController.java
git add arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/adapter/in/rest/GlobalExceptionHandler.java
git commit -m "feat(infra): add AuthController POST /auth/login and 401 error handler"
```

---

## Chunk 5: Infrastructure — Security Config + Bean Wiring

### Task 16: `SecurityConfig` — Spring Security 6 configuration

**Files:**
- Create: `arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/config/SecurityConfig.java`

Key points:
- Uses Spring Security 6 (no `WebSecurityConfigurerAdapter`)
- Public routes: `POST /auth/login`, `POST /users` (registration), all Swagger/OpenAPI paths
- All other routes require a valid JWT
- Stateless sessions (no HTTP session)
- Registers `JwtAuthenticationFilter` before `UsernamePasswordAuthenticationFilter`

- [ ] **Step 1: Create `SecurityConfig.java`**

```java
package com.empresa.user.infrastructure.config;

import com.empresa.user.infrastructure.adapter.in.rest.security.JwtAuthenticationFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // Public endpoints
                        .requestMatchers(HttpMethod.POST, "/auth/login").permitAll()
                        .requestMatchers(HttpMethod.POST, "/users").permitAll()
                        // Swagger / OpenAPI UI
                        .requestMatchers(
                                "/swagger-ui/**",
                                "/swagger-ui.html",
                                "/v3/api-docs/**",
                                "/webjars/**"
                        ).permitAll()
                        // Everything else requires authentication
                        .anyRequest().authenticated()
                )
                .addFilterBefore(jwtAuthenticationFilter,
                        UsernamePasswordAuthenticationFilter.class)
                .build();
    }
}
```

- [ ] **Step 2: Commit**
```bash
git add arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/config/SecurityConfig.java
git commit -m "feat(infra): add SecurityConfig with stateless JWT filter chain"
```

---

### Task 17: Update `BeanConfiguration` to wire `AuthenticateUserUseCase` and updated `CreateUserUseCase`

**Files:**
- Modify: `arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/config/BeanConfiguration.java`

- [ ] **Step 1: Replace `BeanConfiguration.java`**

```java
package com.empresa.user.infrastructure.config;

import com.empresa.user.application.auth.usecase.AuthenticateUserUseCaseImpl;
import com.empresa.user.application.port.in.auth.AuthenticateUserUseCase;
import com.empresa.user.application.port.in.user.CreateUserUseCase;
import com.empresa.user.application.port.in.user.DeleteUserUseCase;
import com.empresa.user.application.port.in.user.GetUserUseCase;
import com.empresa.user.application.port.in.user.UpdateUserUseCase;
import com.empresa.user.application.port.out.persistence.UserRepository;
import com.empresa.user.application.port.out.security.PasswordEncoderPort;
import com.empresa.user.application.port.out.security.TokenGenerator;
import com.empresa.user.application.user.usecase.CreateUserUseCaseImpl;
import com.empresa.user.application.user.usecase.DeleteUserUseCaseImpl;
import com.empresa.user.application.user.usecase.GetUserUseCaseImpl;
import com.empresa.user.application.user.usecase.UpdateUserUseCaseImpl;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class BeanConfiguration {

    @Bean
    public CreateUserUseCase createUserUseCase(UserRepository userRepository,
                                               PasswordEncoderPort passwordEncoder) {
        return new CreateUserUseCaseImpl(userRepository, passwordEncoder);
    }

    @Bean
    public GetUserUseCase getUserUseCase(UserRepository userRepository) {
        return new GetUserUseCaseImpl(userRepository);
    }

    @Bean
    public UpdateUserUseCase updateUserUseCase(UserRepository userRepository) {
        return new UpdateUserUseCaseImpl(userRepository);
    }

    @Bean
    public DeleteUserUseCase deleteUserUseCase(UserRepository userRepository) {
        return new DeleteUserUseCaseImpl(userRepository);
    }

    @Bean
    public AuthenticateUserUseCase authenticateUserUseCase(UserRepository userRepository,
                                                           PasswordEncoderPort passwordEncoder,
                                                           TokenGenerator tokenGenerator) {
        return new AuthenticateUserUseCaseImpl(userRepository, passwordEncoder, tokenGenerator);
    }
}
```

- [ ] **Step 2: Commit**
```bash
git add arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/config/BeanConfiguration.java
git commit -m "feat(infra): wire AuthenticateUserUseCase and updated CreateUserUseCase in BeanConfiguration"
```

---

## Chunk 6: REST API + Config

### Task 18: Update `CreateUserRequest` in OpenAPI spec + `UserRestMapper`

**Files:**
- Modify: `arqui-user-ms-infrastructure/src/main/resources/openapi/user-api.yaml`
- Modify: `arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/adapter/in/rest/UserRestMapper.java`

- [ ] **Step 1: Add `password` to `CreateUserRequest` in `user-api.yaml`**

In the `CreateUserRequest` schema, add:
```yaml
CreateUserRequest:
  type: object
  required:
    - firstName
    - lastName
    - email
    - address
    - password
  properties:
    firstName:
      type: string
    lastName:
      type: string
    email:
      type: string
      format: email
    address:
      $ref: '#/components/schemas/AddressDto'
    password:
      type: string
      format: password
      minLength: 8
```

Also add `roles` to `UserResponse`:
```yaml
UserResponse:
  type: object
  required:
    - id
    - firstName
    - lastName
    - email
    - address
    - roles
  properties:
    id:
      type: string
      format: uuid
    firstName:
      type: string
    lastName:
      type: string
    email:
      type: string
      format: email
    address:
      $ref: '#/components/schemas/AddressDto'
    roles:
      type: array
      items:
        type: string
```

- [ ] **Step 2: Update `UserRestMapper.java`** to handle `password` and `roles`

The existing mapper needs to:
1. Map `createUserRequest.password` → `CreateUserCommand.rawPassword`
2. Map `User.roles` → `UserResponse.roles` (list of role name strings)

```java
package com.empresa.user.infrastructure.adapter.in.rest;

import com.empresa.user.application.user.command.CreateUserCommand;
import com.empresa.user.application.user.command.UpdateUserCommand;
import com.empresa.user.domain.model.Address;
import com.empresa.user.domain.model.Email;
import com.empresa.user.domain.model.User;
import com.empresa.user.infrastructure.adapter.in.rest.model.AddressDto;
import com.empresa.user.infrastructure.adapter.in.rest.model.CreateUserRequest;
import com.empresa.user.infrastructure.adapter.in.rest.model.UpdateUserRequest;
import com.empresa.user.infrastructure.adapter.in.rest.model.UserResponse;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

import java.util.List;

@Mapper(componentModel = "spring")
public interface UserRestMapper {

    @Mapping(target = "email", source = "email", qualifiedByName = "wrapEmail")
    @Mapping(target = "address", source = "address", qualifiedByName = "wrapAddress")
    @Mapping(target = "rawPassword", source = "password")
    CreateUserCommand toCreateCommand(CreateUserRequest request);

    @Mapping(target = "address", source = "address", qualifiedByName = "wrapAddress")
    UpdateUserCommand toUpdateCommand(UpdateUserRequest request);

    @Mapping(target = "id", source = "id.value")
    @Mapping(target = "email", source = "email.value")
    @Mapping(target = "address", source = "address", qualifiedByName = "unwrapAddress")
    @Mapping(target = "roles", source = "roles", qualifiedByName = "unwrapRoles")
    UserResponse toResponse(User user);

    @Named("wrapEmail")
    default Email wrapEmail(String email) {
        return new Email(email);
    }

    @Named("wrapAddress")
    default Address wrapAddress(AddressDto dto) {
        return new Address(dto.getStreet(), dto.getCity(), dto.getZipCode(), dto.getCountry());
    }

    @Named("unwrapAddress")
    default AddressDto unwrapAddress(Address address) {
        var dto = new AddressDto();
        dto.setStreet(address.street());
        dto.setCity(address.city());
        dto.setZipCode(address.zipCode());
        dto.setCountry(address.country());
        return dto;
    }

    @Named("unwrapRoles")
    default List<String> unwrapRoles(java.util.Set<com.empresa.user.domain.model.Role> roles) {
        if (roles == null) return List.of();
        return roles.stream().map(r -> r.name()).toList();
    }
}
```

- [ ] **Step 3: Commit**
```bash
git add arqui-user-ms-infrastructure/src/main/resources/openapi/user-api.yaml
git add arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/adapter/in/rest/UserRestMapper.java
git commit -m "feat(infra): add password to CreateUserRequest, roles to UserResponse, update UserRestMapper"
```

---

### Task 19: Add JWT config to `application.properties`

**Files:**
- Find and modify the boot module's `application.properties` (or `application.yml`).
  - Path: `arqui-user-ms-boot/src/main/resources/application.properties`

- [ ] **Step 1: Add JWT properties**

```properties
# JWT Configuration
# Secret must be ≥32 chars for HMAC-SHA256
jwt.secret=my-super-secret-key-that-is-at-least-32-chars
jwt.expiration-ms=86400000
```

> ⚠️ For production: load `jwt.secret` from environment variable or secrets manager (e.g., `${JWT_SECRET}`).

- [ ] **Step 2: Commit**
```bash
git add arqui-user-ms-boot/src/main/resources/application.properties
git commit -m "feat(boot): add jwt.secret and jwt.expiration-ms properties"
```

---

### Task 20: Build verification

- [ ] **Step 1: Compile the entire project**

```bash
cd /Users/vugarrio_mnst/Trabajo/Tente/Test/2025-arquitectura-test/02-ia/workspace_arqui_ia/arqui-user-ms
./mvnw clean compile -pl arqui-user-ms-domain,arqui-user-ms-application,arqui-user-ms-infrastructure
```

Expected: `BUILD SUCCESS` with no compilation errors.

- [ ] **Step 2: Run tests**

```bash
./mvnw test -pl arqui-user-ms-domain,arqui-user-ms-application
```

Expected: All existing tests pass.

- [ ] **Step 3: Fix any compilation issues** that arise from the domain/application changes (e.g., existing tests that call `User.create()` with the old signature need to be updated to include a `passwordHash` argument like `"$2a$10$dummy"` in test contexts).

- [ ] **Step 4: Final commit**
```bash
git add -A
git commit -m "feat: JWT auth with roles — build verified"
```
