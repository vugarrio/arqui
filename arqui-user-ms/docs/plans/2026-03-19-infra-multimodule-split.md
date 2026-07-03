# Infrastructure Multi-Module Split — Implementation Plan

> **For agentic workers:** REQUIRED: Use superpowers:subagent-driven-development (if subagents available) or superpowers:executing-plans to implement this plan. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Split `arqui-user-ms-infrastructure` (un solo módulo con 20 clases mezcladas) en tres sub-módulos independientes: `persistence`, `security` y `rest`.

**Architecture:** El módulo `arqui-user-ms-infrastructure` pasa de `packaging=jar` a `packaging=pom` (padre de infra). Sus clases se reparten en tres sub-módulos. Las excepciones de infraestructura se mueven al dominio para que puedan ser vistas por `persistence` y `rest` sin crear dependencias cruzadas entre adaptadores. `BeanConfiguration` sube al módulo `boot` (composición root).

**Tech Stack:** Maven multi-módulo · Java 21 · Spring Boot 3.5 · MapStruct 1.5 · JJWT 0.12 · OpenAPI Generator 7.3

---

## Mapa de cambios de ficheros

### Ficheros que se MUEVEN (con cambio de package)

| Origen (actual) | Destino (nuevo módulo) | Nuevo package |
|---|---|---|
| `infrastructure/.../exception/EmailAlreadyExistsException.java` | `domain` | `com.empresa.user.domain.exception` |
| `infrastructure/.../exception/InvalidRefreshTokenException.java` | `domain` | `com.empresa.user.domain.exception` |
| `infrastructure/.../persistence/UserJpaEntity.java` | `infrastructure-persistence` | `com.empresa.user.infrastructure.persistence.entity` |
| `infrastructure/.../persistence/RoleJpaEntity.java` | `infrastructure-persistence` | `com.empresa.user.infrastructure.persistence.entity` |
| `infrastructure/.../persistence/UserPersistenceMapper.java` | `infrastructure-persistence` | `com.empresa.user.infrastructure.persistence.mapper` |
| `infrastructure/.../persistence/RolePersistenceMapper.java` | `infrastructure-persistence` | `com.empresa.user.infrastructure.persistence.mapper` |
| `infrastructure/.../persistence/JpaUserRepository.java` | `infrastructure-persistence` | `com.empresa.user.infrastructure.persistence.repository` |
| `infrastructure/.../persistence/JpaRoleRepository.java` | `infrastructure-persistence` | `com.empresa.user.infrastructure.persistence.repository` |
| `infrastructure/.../persistence/UserPersistenceAdapter.java` | `infrastructure-persistence` | `com.empresa.user.infrastructure.persistence.adapter` |
| `infrastructure/.../persistence/RolePersistenceAdapter.java` | `infrastructure-persistence` | `com.empresa.user.infrastructure.persistence.adapter` |
| `infrastructure/.../security/JwtTokenAdapter.java` | `infrastructure-security` | `com.empresa.user.infrastructure.security` |
| `infrastructure/.../security/BcryptPasswordEncoderAdapter.java` | `infrastructure-security` | `com.empresa.user.infrastructure.security` |
| `infrastructure/.../security/RefreshTokenService.java` | `infrastructure-security` | `com.empresa.user.infrastructure.security` |
| `infrastructure/.../rest/security/JwtAuthenticationFilter.java` | `infrastructure-security` | `com.empresa.user.infrastructure.security` |
| `infrastructure/.../config/SecurityConfig.java` | `infrastructure-security` | `com.empresa.user.infrastructure.security.config` |
| `infrastructure/.../rest/AuthController.java` | `infrastructure-rest` | `com.empresa.user.infrastructure.rest.controller` |
| `infrastructure/.../rest/UserController.java` | `infrastructure-rest` | `com.empresa.user.infrastructure.rest.controller` |
| `infrastructure/.../rest/UserRestMapper.java` | `infrastructure-rest` | `com.empresa.user.infrastructure.rest.mapper` |
| `infrastructure/.../rest/GlobalExceptionHandler.java` | `infrastructure-rest` | `com.empresa.user.infrastructure.rest.exception` |
| `infrastructure/src/main/resources/openapi/user-api.yaml` | `infrastructure-rest` | `src/main/resources/openapi/` |
| `infrastructure/src/main/resources/data-postgres.sql` | `boot` | `src/main/resources/` |
| `infrastructure/.../config/BeanConfiguration.java` | `boot` | `com.empresa.user.boot.config` |

### POMs que se MODIFICAN

| Fichero | Cambio |
|---|---|
| `arqui-user-ms/pom.xml` | Añadir 3 nuevos sub-módulos de infra |
| `arqui-user-ms-infrastructure/pom.xml` | `packaging=jar` → `packaging=pom`; quitar deps y plugin |
| `arqui-user-ms-boot/pom.xml` | Depender de los 3 sub-módulos en vez del único infra |

### POMs que se CREAN

- `arqui-user-ms-infrastructure/arqui-user-ms-infrastructure-persistence/pom.xml`
- `arqui-user-ms-infrastructure/arqui-user-ms-infrastructure-security/pom.xml`
- `arqui-user-ms-infrastructure/arqui-user-ms-infrastructure-rest/pom.xml`

### Grafo de dependencias entre módulos

```
domain ──────────────────────────────────────────────┐
application ──── depends on ──► domain                │
persistence ──── depends on ──► application           │
security ─────── depends on ──► application           │
rest ──────────── depends on ──► application          │
                               + security (AuthController usa RefreshTokenService/JwtTokenAdapter)
boot ──────────── depends on ──► persistence + security + rest
```

> **Trade-off documentado:** `rest` depende de `security` porque `AuthController` llama directamente a `RefreshTokenService` y `JwtTokenAdapter`. Mejora futura: extraer un puerto `AuthTokenService` a la capa `application`.

---

## Chunk 1: Preparación del dominio y conversión del módulo padre

### Task 1: Mover excepciones de infraestructura al dominio

**Files:**
- Create: `arqui-user-ms-domain/src/main/java/com/empresa/user/domain/exception/EmailAlreadyExistsException.java`
- Create: `arqui-user-ms-domain/src/main/java/com/empresa/user/domain/exception/InvalidRefreshTokenException.java`
- Delete: `arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/exception/EmailAlreadyExistsException.java`
- Delete: `arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/exception/InvalidRefreshTokenException.java`

- [ ] **Step 1: Crear `EmailAlreadyExistsException` en domain**

```java
// arqui-user-ms-domain/src/main/java/com/empresa/user/domain/exception/EmailAlreadyExistsException.java
package com.empresa.user.domain.exception;

public class EmailAlreadyExistsException extends DomainException {
    public EmailAlreadyExistsException(String email) {
        super("Email already in use: " + email);
    }
}
```

- [ ] **Step 2: Crear `InvalidRefreshTokenException` en domain**

```java
// arqui-user-ms-domain/src/main/java/com/empresa/user/domain/exception/InvalidRefreshTokenException.java
package com.empresa.user.domain.exception;

public class InvalidRefreshTokenException extends DomainException {
    public InvalidRefreshTokenException(String message) {
        super(message);
    }
}
```

- [ ] **Step 3: Eliminar los ficheros originales de infrastructure/exception/**

```bash
rm arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/exception/EmailAlreadyExistsException.java
rm arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/exception/InvalidRefreshTokenException.java
rmdir arqui-user-ms-infrastructure/src/main/java/com/empresa/user/infrastructure/exception/
```

- [ ] **Step 4: Verificar que domain compila**

```bash
cd arqui-user-ms && mvn compile -pl arqui-user-ms-domain -q
```
Expected: BUILD SUCCESS

---

### Task 2: Convertir `arqui-user-ms-infrastructure` en módulo padre (pom packaging)

**Files:**
- Modify: `arqui-user-ms-infrastructure/pom.xml`

- [ ] **Step 1: Reemplazar el POM de infrastructure para que sea padre sin código**

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
    <parent>
        <groupId>com.empresa.user</groupId>
        <artifactId>arqui-user-ms</artifactId>
        <version>1.0.0-SNAPSHOT</version>
    </parent>
    <modelVersion>4.0.0</modelVersion>

    <artifactId>arqui-user-ms-infrastructure</artifactId>
    <packaging>pom</packaging>
    <name>arqui-user-ms-infrastructure</name>

    <modules>
        <module>arqui-user-ms-infrastructure-persistence</module>
        <module>arqui-user-ms-infrastructure-security</module>
        <module>arqui-user-ms-infrastructure-rest</module>
    </modules>
</project>
```

- [ ] **Step 2: Eliminar el directorio `src` del módulo infrastructure** (el código se moverá a los sub-módulos)

```bash
# OJO: Solo eliminar src después de que los sub-módulos hayan sido creados (Tasks 3-5)
# NO ejecutar este paso todavía — se ejecuta en Task 6
```

---

### Task 3: Actualizar el POM raíz

**Files:**
- Modify: `arqui-user-ms/pom.xml`

- [ ] **Step 1: Añadir los 3 nuevos sub-módulos al POM raíz**

Localizar la sección `<modules>` y reemplazarla por:

```xml
<modules>
    <module>arqui-user-ms-domain</module>
    <module>arqui-user-ms-application</module>
    <module>arqui-user-ms-infrastructure</module>
    <module>arqui-user-ms-infrastructure/arqui-user-ms-infrastructure-persistence</module>
    <module>arqui-user-ms-infrastructure/arqui-user-ms-infrastructure-security</module>
    <module>arqui-user-ms-infrastructure/arqui-user-ms-infrastructure-rest</module>
    <module>arqui-user-ms-boot</module>
</modules>
```

---

## Chunk 2: Crear sub-módulo persistence

### Task 4: Crear `arqui-user-ms-infrastructure-persistence`

**Files a crear:**
- `arqui-user-ms-infrastructure/arqui-user-ms-infrastructure-persistence/pom.xml`
- `...persistence/entity/UserJpaEntity.java`
- `...persistence/entity/RoleJpaEntity.java`
- `...persistence/mapper/UserPersistenceMapper.java`
- `...persistence/mapper/RolePersistenceMapper.java`
- `...persistence/repository/JpaUserRepository.java`
- `...persistence/repository/JpaRoleRepository.java`
- `...persistence/adapter/UserPersistenceAdapter.java`
- `...persistence/adapter/RolePersistenceAdapter.java`

- [ ] **Step 1: Crear la estructura de directorios**

```bash
mkdir -p arqui-user-ms-infrastructure/arqui-user-ms-infrastructure-persistence/src/main/java/com/empresa/user/infrastructure/persistence/entity
mkdir -p arqui-user-ms-infrastructure/arqui-user-ms-infrastructure-persistence/src/main/java/com/empresa/user/infrastructure/persistence/mapper
mkdir -p arqui-user-ms-infrastructure/arqui-user-ms-infrastructure-persistence/src/main/java/com/empresa/user/infrastructure/persistence/repository
mkdir -p arqui-user-ms-infrastructure/arqui-user-ms-infrastructure-persistence/src/main/java/com/empresa/user/infrastructure/persistence/adapter
```

- [ ] **Step 2: Crear el POM de persistence**

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
    <parent>
        <groupId>com.empresa.user</groupId>
        <artifactId>arqui-user-ms-infrastructure</artifactId>
        <version>1.0.0-SNAPSHOT</version>
        <relativePath>../pom.xml</relativePath>
    </parent>
    <modelVersion>4.0.0</modelVersion>

    <artifactId>arqui-user-ms-infrastructure-persistence</artifactId>
    <packaging>jar</packaging>
    <name>arqui-user-ms-infrastructure-persistence</name>

    <dependencies>
        <dependency>
            <groupId>com.empresa.user</groupId>
            <artifactId>arqui-user-ms-application</artifactId>
            <version>${project.version}</version>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-data-jpa</artifactId>
        </dependency>
        <dependency>
            <groupId>org.postgresql</groupId>
            <artifactId>postgresql</artifactId>
            <scope>runtime</scope>
        </dependency>
        <dependency>
            <groupId>org.mapstruct</groupId>
            <artifactId>mapstruct</artifactId>
        </dependency>
    </dependencies>
</project>
```

- [ ] **Step 3: Crear `UserJpaEntity.java`** (mismo código, nuevo package)

```java
package com.empresa.user.infrastructure.persistence.entity;

import jakarta.persistence.*;
import lombok.*;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "users")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor
public class UserJpaEntity {
    @Id private UUID id;
    @Column(nullable = false) private String firstName;
    @Column(nullable = false) private String lastName;
    @Column(nullable = false, unique = true) private String email;
    @Column(nullable = true) private String addressStreet;
    @Column(nullable = true) private String addressCity;
    @Column(nullable = true) private String addressZipCode;
    @Column(nullable = true) private String addressCountry;
    @Column(nullable = false) private String passwordHash;

    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(
        name = "user_roles",
        joinColumns = @JoinColumn(name = "user_id"),
        inverseJoinColumns = @JoinColumn(name = "role_id")
    )
    private Set<RoleJpaEntity> roles = new HashSet<>();
}
```

- [ ] **Step 4: Crear `RoleJpaEntity.java`**

```java
package com.empresa.user.infrastructure.persistence.entity;

import jakarta.persistence.*;
import lombok.*;
import java.util.UUID;

@Entity
@Table(name = "roles")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor
public class RoleJpaEntity {
    @Id private UUID id;
    @Column(nullable = false, unique = true) private String name;
}
```

- [ ] **Step 5: Crear `JpaUserRepository.java`**

```java
package com.empresa.user.infrastructure.persistence.repository;

import com.empresa.user.infrastructure.persistence.entity.UserJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;

public interface JpaUserRepository extends JpaRepository<UserJpaEntity, UUID> {
    Optional<UserJpaEntity> findByEmail(String email);
}
```

- [ ] **Step 6: Crear `JpaRoleRepository.java`**

```java
package com.empresa.user.infrastructure.persistence.repository;

import com.empresa.user.infrastructure.persistence.entity.RoleJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JpaRoleRepository extends JpaRepository<RoleJpaEntity, UUID> {
    Optional<RoleJpaEntity> findByName(String name);
    List<RoleJpaEntity> findByNameIn(Collection<String> names);
}
```

- [ ] **Step 7: Crear `UserPersistenceMapper.java`** (actualizar imports)

```java
package com.empresa.user.infrastructure.persistence.mapper;

import com.empresa.user.domain.model.*;
import com.empresa.user.infrastructure.persistence.entity.RoleJpaEntity;
import com.empresa.user.infrastructure.persistence.entity.UserJpaEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Mapper(componentModel = "spring")
public interface UserPersistenceMapper {

    @Mapping(target = "id", source = "id", qualifiedByName = "unwrapUserId")
    @Mapping(target = "email", source = "email", qualifiedByName = "unwrapEmail")
    @Mapping(target = "addressStreet", source = "address", qualifiedByName = "addressToStreet")
    @Mapping(target = "addressCity", source = "address", qualifiedByName = "addressToCity")
    @Mapping(target = "addressZipCode", source = "address", qualifiedByName = "addressToZipCode")
    @Mapping(target = "addressCountry", source = "address", qualifiedByName = "addressToCountry")
    @Mapping(target = "passwordHash", source = "passwordHash")
    @Mapping(target = "roles", source = "roles", qualifiedByName = "rolesToEntities")
    UserJpaEntity toEntity(User user);

    @Mapping(target = "id", source = "id", qualifiedByName = "wrapUserId")
    @Mapping(target = "email", source = "email", qualifiedByName = "wrapEmail")
    @Mapping(target = "address", source = ".", qualifiedByName = "entityToAddress")
    @Mapping(target = "passwordHash", source = "passwordHash")
    @Mapping(target = "roles", source = "roles", qualifiedByName = "entitiesToRoles")
    User toDomain(UserJpaEntity entity);

    @Named("rolesToEntities")
    default Set<RoleJpaEntity> rolesToEntities(Set<Role> roles) {
        if (roles == null) return new HashSet<>();
        return roles.stream().map(this::roleToEntity).collect(Collectors.toSet());
    }

    @Named("entitiesToRoles")
    default Set<Role> entitiesToRoles(Set<RoleJpaEntity> entities) {
        if (entities == null) return new HashSet<>();
        return entities.stream().map(this::entityToRole).collect(Collectors.toSet());
    }

    default RoleJpaEntity roleToEntity(Role role) {
        return new RoleJpaEntity(role.id().value(), role.name());
    }

    default Role entityToRole(RoleJpaEntity entity) {
        return new Role(new RoleId(entity.getId()), entity.getName());
    }

    @Named("unwrapUserId")
    default UUID unwrapUserId(UserId id) { return id != null ? id.value() : null; }

    @Named("wrapUserId")
    default UserId wrapUserId(UUID id) { return id != null ? new UserId(id) : null; }

    @Named("unwrapEmail")
    default String unwrapEmail(Email email) { return email != null ? email.value() : null; }

    @Named("wrapEmail")
    default Email wrapEmail(String email) { return email != null ? new Email(email) : null; }

    @Named("addressToStreet")
    default String addressToStreet(Address address) { return address != null ? address.street() : null; }

    @Named("addressToCity")
    default String addressToCity(Address address) { return address != null ? address.city() : null; }

    @Named("addressToZipCode")
    default String addressToZipCode(Address address) { return address != null ? address.zipCode() : null; }

    @Named("addressToCountry")
    default String addressToCountry(Address address) { return address != null ? address.country() : null; }

    @Named("entityToAddress")
    default Address entityToAddress(UserJpaEntity entity) {
        if (entity == null || entity.getAddressStreet() == null) return null;
        return new Address(entity.getAddressStreet(), entity.getAddressCity(),
                entity.getAddressZipCode(), entity.getAddressCountry());
    }
}
```

- [ ] **Step 8: Crear `RolePersistenceMapper.java`**

```java
package com.empresa.user.infrastructure.persistence.mapper;

import com.empresa.user.domain.model.Role;
import com.empresa.user.domain.model.RoleId;
import com.empresa.user.infrastructure.persistence.entity.RoleJpaEntity;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;
import java.util.UUID;

@Mapper(componentModel = "spring")
public interface RolePersistenceMapper {
    @Mapping(target = "id", source = "id", qualifiedByName = "unwrapRoleId")
    RoleJpaEntity toEntity(Role role);

    @Mapping(target = "id", source = "id", qualifiedByName = "wrapRoleId")
    Role toDomain(RoleJpaEntity entity);

    @Named("unwrapRoleId")
    default UUID unwrapRoleId(RoleId id) { return id != null ? id.value() : null; }

    @Named("wrapRoleId")
    default RoleId wrapRoleId(UUID id) { return id != null ? new RoleId(id) : null; }
}
```

- [ ] **Step 9: Crear `UserPersistenceAdapter.java`** (import actualizado a nuevo package de excepción)

```java
package com.empresa.user.infrastructure.persistence.adapter;

import com.empresa.user.application.port.out.persistence.UserRepository;
import com.empresa.user.domain.exception.EmailAlreadyExistsException;
import com.empresa.user.domain.model.User;
import com.empresa.user.domain.model.UserId;
import com.empresa.user.infrastructure.persistence.mapper.UserPersistenceMapper;
import com.empresa.user.infrastructure.persistence.repository.JpaUserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class UserPersistenceAdapter implements UserRepository {

    private final JpaUserRepository jpaUserRepository;
    private final UserPersistenceMapper mapper;

    @Override
    public User save(User user) {
        try {
            var entity = mapper.toEntity(user);
            var savedEntity = jpaUserRepository.saveAndFlush(entity);
            return mapper.toDomain(savedEntity);
        } catch (DataIntegrityViolationException ex) {
            throw new EmailAlreadyExistsException(user.email().value());
        }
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

- [ ] **Step 10: Crear `RolePersistenceAdapter.java`**

```java
package com.empresa.user.infrastructure.persistence.adapter;

import com.empresa.user.application.port.out.persistence.RoleRepository;
import com.empresa.user.domain.model.Role;
import com.empresa.user.infrastructure.persistence.mapper.RolePersistenceMapper;
import com.empresa.user.infrastructure.persistence.repository.JpaRoleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import java.util.Collection;
import java.util.List;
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
    public List<Role> findAllByNameIn(Collection<String> names) {
        return jpaRoleRepository.findByNameIn(names).stream().map(mapper::toDomain).toList();
    }

    @Override
    public Role save(Role role) {
        return mapper.toDomain(jpaRoleRepository.save(mapper.toEntity(role)));
    }
}
```

- [ ] **Step 11: Compilar solo persistence para verificar**

```bash
cd arqui-user-ms && mvn compile -pl arqui-user-ms-infrastructure/arqui-user-ms-infrastructure-persistence -am -q
```
Expected: BUILD SUCCESS

---

## Chunk 3: Crear sub-módulo security

### Task 5: Crear `arqui-user-ms-infrastructure-security`

**Files a crear:**
- `arqui-user-ms-infrastructure/arqui-user-ms-infrastructure-security/pom.xml`
- `...security/JwtTokenAdapter.java`
- `...security/BcryptPasswordEncoderAdapter.java`
- `...security/RefreshTokenService.java`
- `...security/JwtAuthenticationFilter.java`
- `...security/config/SecurityConfig.java`

- [ ] **Step 1: Crear la estructura de directorios**

```bash
mkdir -p arqui-user-ms-infrastructure/arqui-user-ms-infrastructure-security/src/main/java/com/empresa/user/infrastructure/security/config
```

- [ ] **Step 2: Crear el POM de security**

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
    <parent>
        <groupId>com.empresa.user</groupId>
        <artifactId>arqui-user-ms-infrastructure</artifactId>
        <version>1.0.0-SNAPSHOT</version>
        <relativePath>../pom.xml</relativePath>
    </parent>
    <modelVersion>4.0.0</modelVersion>

    <artifactId>arqui-user-ms-infrastructure-security</artifactId>
    <packaging>jar</packaging>
    <name>arqui-user-ms-infrastructure-security</name>

    <dependencies>
        <dependency>
            <groupId>com.empresa.user</groupId>
            <artifactId>arqui-user-ms-application</artifactId>
            <version>${project.version}</version>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-security</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-web</artifactId>
        </dependency>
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
    </dependencies>
</project>
```

- [ ] **Step 3: Crear `JwtTokenAdapter.java`** (nuevo package)

```java
package com.empresa.user.infrastructure.security;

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
import java.util.Objects;

@Component
public class JwtTokenAdapter implements TokenGenerator {

    private static final String ROLES_CLAIM = "roles";
    private static final String ROLE_PREFIX = "ROLE_";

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
                .map(role -> role.name()).filter(Objects::nonNull)
                .map(String::trim).filter(role -> !role.isEmpty())
                .map(JwtTokenAdapter::normalizeRole).distinct().toList();
        return Jwts.builder()
                .subject(user.id().value().toString())
                .claim("email", user.email().value())
                .claim(ROLES_CLAIM, roles)
                .issuedAt(now).expiration(expiry).signWith(signingKey).compact();
    }

    public String generateFromClaims(String subject, String email, List<String> roles) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + expirationMs);
        return Jwts.builder()
                .subject(subject).claim("email", email).claim(ROLES_CLAIM, roles)
                .issuedAt(now).expiration(expiry).signWith(signingKey).compact();
    }

    public SecretKey signingKey() { return signingKey; }

    static String normalizeRole(String role) {
        return role.startsWith(ROLE_PREFIX) ? role : ROLE_PREFIX + role;
    }
}
```

- [ ] **Step 4: Crear `BcryptPasswordEncoderAdapter.java`**

```java
package com.empresa.user.infrastructure.security;

import com.empresa.user.application.port.out.security.PasswordEncoderPort;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class BcryptPasswordEncoderAdapter implements PasswordEncoderPort {
    private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder();

    @Override
    public String encode(String rawPassword) { return bcrypt.encode(rawPassword); }

    @Override
    public boolean matches(String rawPassword, String encodedPassword) {
        return bcrypt.matches(rawPassword, encodedPassword);
    }
}
```

- [ ] **Step 5: Crear `RefreshTokenService.java`** (import actualizado)

```java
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

    public RefreshTokenService(
            JwtTokenAdapter jwtTokenAdapter,
            @Value("${jwt.refresh-expiration-ms:604800000}") long refreshExpirationMs) {
        this.jwtTokenAdapter = jwtTokenAdapter;
        this.refreshExpirationMs = refreshExpirationMs;
    }

    public String generate(String subject, String email, List<String> roles) {
        Date now = new Date();
        Date expiry = new Date(now.getTime() + refreshExpirationMs);
        return Jwts.builder()
                .subject(subject).claim("email", email).claim(ROLES_CLAIM, roles)
                .claim(TOKEN_TYPE_CLAIM, TOKEN_TYPE_REFRESH)
                .issuedAt(now).expiration(expiry).signWith(jwtTokenAdapter.signingKey()).compact();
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
            if (!TOKEN_TYPE_REFRESH.equals(claims.get(TOKEN_TYPE_CLAIM, String.class))) {
                throw new InvalidRefreshTokenException("Token is not a refresh token");
            }
            return claims;
        } catch (JwtException ex) {
            throw new InvalidRefreshTokenException("Invalid or expired refresh token: " + ex.getMessage());
        }
    }
}
```

- [ ] **Step 6: Crear `JwtAuthenticationFilter.java`** (nuevo package)

```java
package com.empresa.user.infrastructure.security;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import javax.crypto.SecretKey;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

@Component
@Slf4j
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private static final String AUTHORIZATION_HEADER = "Authorization";
    private static final String BEARER_PREFIX = "Bearer ";
    private static final String ROLES_CLAIM = "roles";
    private static final String ROLE_PREFIX = "ROLE_";

    private final SecretKey signingKey;

    public JwtAuthenticationFilter(@Value("${jwt.secret}") String secret) {
        this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        log.debug("JwtAuthenticationFilter initialized (signing key length={})", signingKey.getEncoded().length);
    }

    @Override
    protected void doFilterInternal(@NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response, @NonNull FilterChain filterChain)
            throws ServletException, IOException {
        String header = request.getHeader(AUTHORIZATION_HEADER);
        if (header == null || !header.startsWith(BEARER_PREFIX)) {
            filterChain.doFilter(request, response);
            return;
        }
        String token = header.substring(BEARER_PREFIX.length());
        try {
            Claims claims = Jwts.parser().verifyWith(signingKey).build()
                    .parseSignedClaims(token).getPayload();
            List<?> rawRoles = claims.get(ROLES_CLAIM, List.class);
            List<SimpleGrantedAuthority> authorities = rawRoles == null ? List.of()
                    : rawRoles.stream().filter(Objects::nonNull).map(Object::toString)
                            .map(String::trim).filter(r -> !r.isEmpty())
                            .map(r -> r.startsWith(ROLE_PREFIX) ? r : ROLE_PREFIX + r)
                            .distinct().map(SimpleGrantedAuthority::new).toList();
            if (SecurityContextHolder.getContext().getAuthentication() == null) {
                SecurityContextHolder.getContext().setAuthentication(
                        new UsernamePasswordAuthenticationToken(claims.getSubject(), null, authorities));
            }
        } catch (Exception e) {
            SecurityContextHolder.clearContext();
            log.warn("Invalid JWT token for {}: {}", request.getRequestURI(), e.getMessage());
        }
        filterChain.doFilter(request, response);
    }
}
```

- [ ] **Step 7: Crear `SecurityConfig.java`** (import actualizado)

```java
package com.empresa.user.infrastructure.security.config;

import com.empresa.user.infrastructure.security.JwtAuthenticationFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.core.GrantedAuthorityDefaults;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private static final String ROLE_PREFIX = "ROLE_";
    private final JwtAuthenticationFilter jwtAuthenticationFilter;

    @Bean
    public GrantedAuthorityDefaults grantedAuthorityDefaults() {
        return new GrantedAuthorityDefaults(ROLE_PREFIX);
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(List.of("http://localhost:5173"));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.POST, "/auth/login").permitAll()
                        .requestMatchers(HttpMethod.POST, "/auth/register").permitAll()
                        .requestMatchers(HttpMethod.POST, "/auth/refresh").permitAll()
                        .requestMatchers(HttpMethod.POST, "/users").permitAll()
                        .requestMatchers("/actuator/**").permitAll()
                        .requestMatchers("/swagger-ui/**", "/swagger-ui.html",
                                "/v3/api-docs/**", "/webjars/**").permitAll()
                        .anyRequest().authenticated()
                )
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }
}
```

- [ ] **Step 8: Compilar security para verificar**

```bash
cd arqui-user-ms && mvn compile -pl arqui-user-ms-infrastructure/arqui-user-ms-infrastructure-security -am -q
```
Expected: BUILD SUCCESS

---

## Chunk 4: Crear sub-módulo rest

### Task 6: Crear `arqui-user-ms-infrastructure-rest`

**Files a crear:**
- `arqui-user-ms-infrastructure/arqui-user-ms-infrastructure-rest/pom.xml`
- `...rest/controller/AuthController.java`
- `...rest/controller/UserController.java`
- `...rest/mapper/UserRestMapper.java`
- `...rest/exception/GlobalExceptionHandler.java`
- `src/main/resources/openapi/user-api.yaml` (copiar desde infrastructure)

- [ ] **Step 1: Crear la estructura de directorios**

```bash
mkdir -p arqui-user-ms-infrastructure/arqui-user-ms-infrastructure-rest/src/main/java/com/empresa/user/infrastructure/rest/controller
mkdir -p arqui-user-ms-infrastructure/arqui-user-ms-infrastructure-rest/src/main/java/com/empresa/user/infrastructure/rest/mapper
mkdir -p arqui-user-ms-infrastructure/arqui-user-ms-infrastructure-rest/src/main/java/com/empresa/user/infrastructure/rest/exception
mkdir -p arqui-user-ms-infrastructure/arqui-user-ms-infrastructure-rest/src/main/resources/openapi
```

- [ ] **Step 2: Copiar `user-api.yaml`**

```bash
cp arqui-user-ms-infrastructure/src/main/resources/openapi/user-api.yaml \
   arqui-user-ms-infrastructure/arqui-user-ms-infrastructure-rest/src/main/resources/openapi/user-api.yaml
```

- [ ] **Step 3: Crear el POM de rest** (incluye OpenAPI Generator plugin)

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 http://maven.apache.org/xsd/maven-4.0.0.xsd">
    <parent>
        <groupId>com.empresa.user</groupId>
        <artifactId>arqui-user-ms-infrastructure</artifactId>
        <version>1.0.0-SNAPSHOT</version>
        <relativePath>../pom.xml</relativePath>
    </parent>
    <modelVersion>4.0.0</modelVersion>

    <artifactId>arqui-user-ms-infrastructure-rest</artifactId>
    <packaging>jar</packaging>
    <name>arqui-user-ms-infrastructure-rest</name>

    <dependencies>
        <dependency>
            <groupId>com.empresa.user</groupId>
            <artifactId>arqui-user-ms-application</artifactId>
            <version>${project.version}</version>
        </dependency>
        <!-- rest depende de security porque AuthController usa RefreshTokenService y JwtTokenAdapter -->
        <dependency>
            <groupId>com.empresa.user</groupId>
            <artifactId>arqui-user-ms-infrastructure-security</artifactId>
            <version>${project.version}</version>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-web</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-validation</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springdoc</groupId>
            <artifactId>springdoc-openapi-starter-webmvc-ui</artifactId>
        </dependency>
        <dependency>
            <groupId>io.swagger.core.v3</groupId>
            <artifactId>swagger-annotations</artifactId>
        </dependency>
        <dependency>
            <groupId>org.openapitools</groupId>
            <artifactId>jackson-databind-nullable</artifactId>
        </dependency>
        <dependency>
            <groupId>org.mapstruct</groupId>
            <artifactId>mapstruct</artifactId>
        </dependency>
    </dependencies>

    <build>
        <plugins>
            <plugin>
                <groupId>org.openapitools</groupId>
                <artifactId>openapi-generator-maven-plugin</artifactId>
                <version>${openapi-generator.version}</version>
                <executions>
                    <execution>
                        <goals><goal>generate</goal></goals>
                        <configuration>
                            <inputSpec>${project.basedir}/src/main/resources/openapi/user-api.yaml</inputSpec>
                            <generatorName>spring</generatorName>
                            <apiPackage>com.empresa.user.infrastructure.rest.api</apiPackage>
                            <modelPackage>com.empresa.user.infrastructure.rest.model</modelPackage>
                            <configOptions>
                                <delegatePattern>false</delegatePattern>
                                <interfaceOnly>true</interfaceOnly>
                                <useSpringBoot3>true</useSpringBoot3>
                                <useTags>true</useTags>
                                <dateLibrary>java8</dateLibrary>
                                <openApiNullable>true</openApiNullable>
                            </configOptions>
                        </configuration>
                    </execution>
                </executions>
            </plugin>
        </plugins>
    </build>
</project>
```

- [ ] **Step 4: Crear `AuthController.java`** (imports actualizados)

```java
package com.empresa.user.infrastructure.rest.controller;

import com.empresa.user.application.auth.command.AuthenticateCommand;
import com.empresa.user.application.port.in.auth.AuthenticateUserUseCase;
import com.empresa.user.application.port.in.user.AssignRolesUseCase;
import com.empresa.user.application.port.in.user.CreateUserUseCase;
import com.empresa.user.application.user.command.AssignRolesCommand;
import com.empresa.user.application.user.command.CreateUserCommand;
import com.empresa.user.domain.model.Email;
import com.empresa.user.infrastructure.rest.api.AuthApi;
import com.empresa.user.infrastructure.rest.model.LoginRequest;
import com.empresa.user.infrastructure.rest.model.LoginResponse;
import com.empresa.user.infrastructure.rest.model.RefreshRequest;
import com.empresa.user.infrastructure.rest.model.RegisterRequest;
import com.empresa.user.infrastructure.security.JwtTokenAdapter;
import com.empresa.user.infrastructure.security.RefreshTokenService;
import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Set;

@RestController
@RequiredArgsConstructor
public class AuthController implements AuthApi {

    private static final String ROLES_CLAIM = "roles";
    private static final String DEFAULT_ROLE = "ROLE_USER";

    private final AuthenticateUserUseCase authenticateUserUseCase;
    private final CreateUserUseCase createUserUseCase;
    private final AssignRolesUseCase assignRolesUseCase;
    private final RefreshTokenService refreshTokenService;
    private final JwtTokenAdapter jwtTokenAdapter;

    @Override
    public ResponseEntity<LoginResponse> login(LoginRequest loginRequest) {
        String accessToken = authenticateUserUseCase.execute(
                new AuthenticateCommand(loginRequest.getEmail(), loginRequest.getPassword()));
        Claims claims = refreshTokenService.parseClaims(accessToken);
        List<String> roles = claims.get(ROLES_CLAIM, List.class);
        String refreshToken = refreshTokenService.generate(
                claims.getSubject(), claims.get("email", String.class), roles);
        return ResponseEntity.ok(buildResponse(accessToken, refreshToken));
    }

    @Override
    public ResponseEntity<LoginResponse> register(RegisterRequest registerRequest) {
        var command = new CreateUserCommand(registerRequest.getFirstName(),
                registerRequest.getLastName(), new Email(registerRequest.getEmail()),
                null, registerRequest.getPassword());
        var createdUser = createUserUseCase.execute(command);
        assignRolesUseCase.execute(new AssignRolesCommand(
                createdUser.id().value().toString(), Set.of(DEFAULT_ROLE)));
        String accessToken = authenticateUserUseCase.execute(
                new AuthenticateCommand(registerRequest.getEmail(), registerRequest.getPassword()));
        Claims claims = refreshTokenService.parseClaims(accessToken);
        List<String> roles = claims.get(ROLES_CLAIM, List.class);
        String refreshToken = refreshTokenService.generate(
                claims.getSubject(), claims.get("email", String.class), roles);
        return ResponseEntity.status(HttpStatus.CREATED).body(buildResponse(accessToken, refreshToken));
    }

    @Override
    public ResponseEntity<LoginResponse> refresh(RefreshRequest refreshRequest) {
        Claims claims = refreshTokenService.validateAndGetClaims(refreshRequest.getRefreshToken());
        List<String> roles = claims.get(ROLES_CLAIM, List.class);
        String newAccessToken = jwtTokenAdapter.generateFromClaims(
                claims.getSubject(), claims.get("email", String.class), roles);
        String newRefreshToken = refreshTokenService.generate(
                claims.getSubject(), claims.get("email", String.class), roles);
        return ResponseEntity.ok(buildResponse(newAccessToken, newRefreshToken));
    }

    private LoginResponse buildResponse(String accessToken, String refreshToken) {
        var response = new LoginResponse();
        response.setToken(accessToken);
        response.setRefreshToken(refreshToken);
        return response;
    }
}
```

- [ ] **Step 5: Crear `UserController.java`** (imports actualizados)

```java
package com.empresa.user.infrastructure.rest.controller;

import com.empresa.user.application.port.in.user.*;
import com.empresa.user.application.user.command.*;
import com.empresa.user.domain.model.UserId;
import com.empresa.user.infrastructure.rest.api.UsersApi;
import com.empresa.user.infrastructure.rest.mapper.UserRestMapper;
import com.empresa.user.infrastructure.rest.model.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.RestController;
import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class UserController implements UsersApi {

    private final CreateUserUseCase createUserUseCase;
    private final GetUserUseCase getUserUseCase;
    private final UpdateUserUseCase updateUserUseCase;
    private final DeleteUserUseCase deleteUserUseCase;
    private final AssignRolesUseCase assignRolesUseCase;
    private final UserRestMapper mapper;

    @Override
    public ResponseEntity<UserResponse> createUser(CreateUserRequest createUserRequest) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(mapper.toResponse(createUserUseCase.execute(mapper.toCreateCommand(createUserRequest))));
    }

    @Override
    public ResponseEntity<UserResponse> getUserById(UUID id) {
        return ResponseEntity.ok(mapper.toResponse(getUserUseCase.execute(new UserId(id))));
    }

    @Override
    public ResponseEntity<UserResponse> updateUser(UUID id, UpdateUserRequest updateUserRequest) {
        return ResponseEntity.ok(mapper.toResponse(
                updateUserUseCase.execute(new UserId(id), mapper.toUpdateCommand(updateUserRequest))));
    }

    @Override
    public ResponseEntity<Void> deleteUser(UUID id) {
        deleteUserUseCase.execute(new UserId(id));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<UserResponse> assignRoles(UUID id, AssignRolesRequest assignRolesRequest) {
        return ResponseEntity.ok(mapper.toResponse(
                assignRolesUseCase.execute(mapper.toAssignCommand(id, assignRolesRequest))));
    }

    @Override
    public ResponseEntity<UserResponse> getCurrentUser() {
        var principal = SecurityContextHolder.getContext().getAuthentication().getName();
        return ResponseEntity.ok(mapper.toResponse(
                getUserUseCase.execute(new UserId(UUID.fromString(principal)))));
    }
}
```

- [ ] **Step 6: Crear `UserRestMapper.java`** (imports actualizados)

```java
package com.empresa.user.infrastructure.rest.mapper;

import com.empresa.user.application.user.command.*;
import com.empresa.user.domain.model.*;
import com.empresa.user.infrastructure.rest.model.*;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.Named;

import java.util.*;

@Mapper(componentModel = "spring")
public interface UserRestMapper {

    @Mapping(target = "email", source = "email", qualifiedByName = "mapEmailToDomain")
    @Mapping(target = "rawPassword", source = "password")
    CreateUserCommand toCreateCommand(CreateUserRequest request);

    UpdateUserCommand toUpdateCommand(UpdateUserRequest request);

    default AssignRolesCommand toAssignCommand(UUID userId, AssignRolesRequest request) {
        return new AssignRolesCommand(
                userId != null ? userId.toString() : null,
                request != null && request.getRoles() != null ? Set.copyOf(request.getRoles()) : Set.of()
        );
    }

    @Mapping(target = "id", source = "id", qualifiedByName = "mapUserIdToUUID")
    @Mapping(target = "email", source = "email", qualifiedByName = "mapEmailToString")
    @Mapping(target = "roles", source = "roles", qualifiedByName = "mapRolesToStrings")
    UserResponse toResponse(User user);

    Address map(AddressDto value);
    AddressDto map(Address value);

    @Named("mapUserIdToUUID")
    default UUID mapUserIdToUUID(UserId id) { return id != null ? id.value() : null; }

    @Named("mapEmailToString")
    default String mapEmailToString(Email email) { return email != null ? email.value() : null; }

    @Named("mapEmailToDomain")
    default Email mapEmailToDomain(String email) { return email != null ? new Email(email) : null; }

    @Named("mapRolesToStrings")
    default List<String> mapRolesToStrings(Set<Role> roles) {
        if (roles == null) return List.of();
        return roles.stream().map(Role::name).toList();
    }
}
```

- [ ] **Step 7: Crear `GlobalExceptionHandler.java`** (imports actualizados)

```java
package com.empresa.user.infrastructure.rest.exception;

import com.empresa.user.domain.exception.DomainException;
import com.empresa.user.domain.exception.EmailAlreadyExistsException;
import com.empresa.user.domain.exception.InvalidEmailException;
import com.empresa.user.domain.exception.InvalidRefreshTokenException;
import com.empresa.user.domain.exception.UserNotFoundException;
import com.empresa.user.infrastructure.rest.model.ErrorResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import java.time.OffsetDateTime;

@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(UserNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleUserNotFound(UserNotFoundException ex) {
        return buildErrorResponse(HttpStatus.NOT_FOUND, ex.getMessage());
    }

    @ExceptionHandler(com.empresa.user.domain.exception.InvalidCredentialsException.class)
    public ResponseEntity<ErrorResponse> handleInvalidCredentials(
            com.empresa.user.domain.exception.InvalidCredentialsException ex) {
        return buildErrorResponse(HttpStatus.UNAUTHORIZED, ex.getMessage());
    }

    @ExceptionHandler(InvalidRefreshTokenException.class)
    public ResponseEntity<ErrorResponse> handleInvalidRefreshToken(InvalidRefreshTokenException ex) {
        return buildErrorResponse(HttpStatus.UNAUTHORIZED, ex.getMessage());
    }

    @ExceptionHandler(EmailAlreadyExistsException.class)
    public ResponseEntity<ErrorResponse> handleEmailAlreadyExists(EmailAlreadyExistsException ex) {
        return buildErrorResponse(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler({InvalidEmailException.class, IllegalArgumentException.class})
    public ResponseEntity<ErrorResponse> handleValidation(Exception ex) {
        return buildErrorResponse(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(DomainException.class)
    public ResponseEntity<ErrorResponse> handleDomainException(DomainException ex) {
        log.warn("Business rule violation: {}", ex.getMessage());
        return buildErrorResponse(HttpStatus.UNPROCESSABLE_ENTITY, ex.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGeneric(Exception ex) {
        log.error("Unhandled exception", ex);
        return buildErrorResponse(HttpStatus.INTERNAL_SERVER_ERROR, "An unexpected error occurred");
    }

    private ResponseEntity<ErrorResponse> buildErrorResponse(HttpStatus status, String message) {
        var error = new ErrorResponse();
        error.setStatus(status.value());
        error.setMessage(message);
        error.setTimestamp(OffsetDateTime.now());
        return ResponseEntity.status(status).body(error);
    }
}
```

- [ ] **Step 8: Compilar rest para verificar**

```bash
cd arqui-user-ms && mvn compile -pl arqui-user-ms-infrastructure/arqui-user-ms-infrastructure-rest -am -q
```
Expected: BUILD SUCCESS

---

## Chunk 5: Actualizar boot y limpiar módulo infrastructure viejo

### Task 7: Mover `BeanConfiguration` y `data-postgres.sql` al módulo boot

**Files:**
- Create: `arqui-user-ms-boot/src/main/java/com/empresa/user/boot/config/BeanConfiguration.java`
- Create: copiar `data-postgres.sql` a boot resources
- Modify: `arqui-user-ms-boot/pom.xml`

- [ ] **Step 1: Crear `BeanConfiguration.java` en boot** (package actualizado, imports nuevos)

```java
package com.empresa.user.boot.config;

import com.empresa.user.application.auth.usecase.AuthenticateUserUseCaseImpl;
import com.empresa.user.application.port.in.auth.AuthenticateUserUseCase;
import com.empresa.user.application.port.in.user.*;
import com.empresa.user.application.port.out.persistence.RoleRepository;
import com.empresa.user.application.port.out.persistence.UserRepository;
import com.empresa.user.application.port.out.security.PasswordEncoderPort;
import com.empresa.user.application.port.out.security.TokenGenerator;
import com.empresa.user.application.user.usecase.*;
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

    @Bean
    public AssignRolesUseCase assignRolesUseCase(UserRepository userRepository,
                                                 RoleRepository roleRepository) {
        return new AssignRolesUseCaseImpl(userRepository, roleRepository);
    }
}
```

- [ ] **Step 2: Copiar `data-postgres.sql` a boot**

```bash
cp arqui-user-ms-infrastructure/src/main/resources/data-postgres.sql \
   arqui-user-ms-boot/src/main/resources/data-postgres.sql
```

- [ ] **Step 3: Actualizar el POM de boot** — cambiar la dependencia de `arqui-user-ms-infrastructure` por los 3 sub-módulos

En `arqui-user-ms-boot/pom.xml`, reemplazar:

```xml
<!-- ELIMINAR -->
<dependency>
    <groupId>com.empresa.user</groupId>
    <artifactId>arqui-user-ms-infrastructure</artifactId>
    <version>${project.version}</version>
</dependency>
```

Por:

```xml
<!-- AÑADIR los 3 sub-módulos -->
<dependency>
    <groupId>com.empresa.user</groupId>
    <artifactId>arqui-user-ms-infrastructure-persistence</artifactId>
    <version>${project.version}</version>
</dependency>
<dependency>
    <groupId>com.empresa.user</groupId>
    <artifactId>arqui-user-ms-infrastructure-security</artifactId>
    <version>${project.version}</version>
</dependency>
<dependency>
    <groupId>com.empresa.user</groupId>
    <artifactId>arqui-user-ms-infrastructure-rest</artifactId>
    <version>${project.version}</version>
</dependency>
```

También eliminar de `boot/pom.xml` las dependencias redundantes de spring-security-core/config/web (ya vienen transitivamente de `infrastructure-security`).

---

### Task 8: Eliminar el src del módulo infrastructure antiguo

- [ ] **Step 1: Eliminar el directorio src del módulo infrastructure padre**

```bash
rm -rf arqui-user-ms-infrastructure/src/
```

> Este paso solo se ejecuta cuando los 3 sub-módulos ya tienen todo el código (Tasks 4-7 completadas).

---

### Task 9: Actualizar el test de integración

El test `AuthLoginIntegrationTest.java` importa las clases de persistencia con los paquetes antiguos. Actualizar los imports:

**File:** `arqui-user-ms-boot/src/test/java/com/empresa/user/boot/AuthLoginIntegrationTest.java`

- [ ] **Step 1: Actualizar imports en el test**

Cambiar:
```java
import com.empresa.user.infrastructure.adapter.out.persistence.JpaRoleRepository;
import com.empresa.user.infrastructure.adapter.out.persistence.JpaUserRepository;
import com.empresa.user.infrastructure.adapter.out.persistence.RoleJpaEntity;
import com.empresa.user.infrastructure.adapter.out.persistence.UserJpaEntity;
```

Por:
```java
import com.empresa.user.infrastructure.persistence.repository.JpaRoleRepository;
import com.empresa.user.infrastructure.persistence.repository.JpaUserRepository;
import com.empresa.user.infrastructure.persistence.entity.RoleJpaEntity;
import com.empresa.user.infrastructure.persistence.entity.UserJpaEntity;
```

---

## Chunk 6: Verificación final

### Task 10: Build completo y verificación

- [ ] **Step 1: Build completo desde la raíz**

```bash
cd arqui-user-ms && mvn clean install -DskipTests -q
```
Expected: BUILD SUCCESS con los 7 módulos:
```
arqui-user-ms .............. SUCCESS
arqui-user-ms-domain ........ SUCCESS
arqui-user-ms-application ... SUCCESS
arqui-user-ms-infrastructure . SUCCESS
arqui-user-ms-infrastructure-persistence . SUCCESS
arqui-user-ms-infrastructure-security ..... SUCCESS
arqui-user-ms-infrastructure-rest ......... SUCCESS
arqui-user-ms-boot ........... SUCCESS
```

- [ ] **Step 2: Ejecutar tests de integración**

```bash
cd arqui-user-ms && mvn test -pl arqui-user-ms-boot
```
Expected: Tests run: 1, Failures: 0, Errors: 0

- [ ] **Step 3: Arrancar el microservicio y verificar**

```bash
java -jar arqui-user-ms-boot/target/arqui-user-ms-boot-1.0.0-SNAPSHOT.jar
```
Expected: `Started UserApplication` sin errores.

- [ ] **Step 4: Smoke test — POST /auth/login**

```bash
curl -s -X POST http://localhost:8081/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"admin@empresa.com","password":"Admin1234!"}' | jq .
```
Expected: `{"token":"...","refreshToken":"..."}` con HTTP 200.

- [ ] **Step 5: Verificar Swagger UI**

Abrir `http://localhost:8081/swagger-ui.html` — debe mostrar todos los endpoints.
