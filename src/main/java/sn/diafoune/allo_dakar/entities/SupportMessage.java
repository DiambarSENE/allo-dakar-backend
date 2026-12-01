package sn.diafoune.allo_dakar.entities;

import jakarta.persistence.Column;
import java.time.Instant;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "support_messages")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
@EqualsAndHashCode(callSuper = true)
public class SupportMessage extends BaseEntity {
    /** Null pour un message envoyé par un visiteur non connecté (chat flottant public). */
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "user_id")
    private User user;
    /** Obligatoire pour un visiteur anonyme ; facultatif pour un utilisateur connecté. */
    @Column(length = 30) private String phoneNumber;
    @Column(nullable = false, length = 2000) private String message;
    @Column(nullable = false) @Builder.Default private boolean fromStaff = false;
    /** Renseigné quand l'équipe a rappelé un visiteur sans compte (sans effet pour les utilisateurs connectés). */
    private Instant handledAt;
}
