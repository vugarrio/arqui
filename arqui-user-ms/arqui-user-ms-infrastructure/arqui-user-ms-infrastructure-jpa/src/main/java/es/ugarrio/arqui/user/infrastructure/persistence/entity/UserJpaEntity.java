package es.ugarrio.arqui.user.infrastructure.persistence.entity;

import es.ugarrio.arqui.user.domain.model.UserStatus;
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

    @Column(nullable = false)
    @Enumerated(EnumType.STRING)
    private UserStatus status;

    /**
     * Token de concurrencia optimista. `long` PRIMITIVO a propósito, nunca `Long`:
     * JpaMetamodelEntityInformation.isNew() decide entre persist() y merge() mirando la versión
     * SOLO cuando es un wrapper, de modo que un `Long` a null haría que un usuario existente se
     * tratara como nuevo → persist() → violación de PK. Con primitivo, isNew() cae al criterio del
     * id (no nulo → merge) e Hibernate emite UPDATE ... WHERE id = ? AND version = ?.
     */
    @Version
    @Column(nullable = false)
    private long version;

    @ManyToMany(fetch = FetchType.EAGER)
    @JoinTable(
        name = "user_roles",
        joinColumns = @JoinColumn(name = "user_id"),
        inverseJoinColumns = @JoinColumn(name = "role_id")
    )
    private Set<RoleJpaEntity> roles = new HashSet<>();
}
