package es.ugarrio.arqui.user.infrastructure.persistence.entity;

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
