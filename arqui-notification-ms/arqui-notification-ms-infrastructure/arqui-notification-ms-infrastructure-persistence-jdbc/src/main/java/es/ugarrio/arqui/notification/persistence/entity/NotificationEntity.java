package es.ugarrio.arqui.notification.persistence.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Transient;
import org.springframework.data.domain.Persistable;
import org.springframework.data.relational.core.mapping.Column;
import org.springframework.data.relational.core.mapping.Table;

import java.time.Instant;
import java.util.UUID;

/**
 * Entidad de persistencia Spring Data JDBC para la tabla notifications.
 *
 * Decisiones:
 * - Spring Data JDBC (no JPA): sin contexto de persistencia, sin lazy loading,
 *   sin cache de primer nivel. Mas simple y predecible.
 * - UUID v7 como PK: generado en el adapter antes de persistir (time-ordered).
 * - Implementa Persistable para que Spring Data JDBC distinga INSERT de UPDATE
 *   cuando el id ya viene asignado. El flag isNew es @Transient (no se persiste).
 * - channel y status almacenados como VARCHAR para legibilidad en BD.
 * - No usa @Data de Lombok: getters/setters explicitos via @Getter/@Setter.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Table("notifications")
public class NotificationEntity implements Persistable<UUID> {

    @Id
    @Column("id")
    private UUID id;

    @Transient
    @Builder.Default
    private boolean isNew = false;

    @Override
    public boolean isNew() {
        return isNew;
    }

    @Column("user_id")
    private UUID userId;

    @Column("channel")
    private String channel;

    @Column("status")
    private String status;

    @Column("priority")
    private String priority;

    @Column("subject")
    private String subject;

    @Column("body")
    private String body;

    @Column("recipient")
    private String recipient;

    @Column("created_at")
    private Instant createdAt;

    @Column("sent_at")
    private Instant sentAt;

    @Column("read_at")
    private Instant readAt;
}
