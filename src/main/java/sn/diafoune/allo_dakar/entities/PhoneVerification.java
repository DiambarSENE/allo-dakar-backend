package sn.diafoune.allo_dakar.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** Code SMS de vérification d'un numéro (haché + salé, jamais en clair). */
@Entity
@Table(name = "phone_verifications")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
@EqualsAndHashCode(callSuper = true)
public class PhoneVerification extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY) @JoinColumn(name = "user_id", nullable = false)
    private User user;
    @Column(nullable = false, length = 20) private String phone;
    @Column(nullable = false, length = 64) private String codeHash;
    @Column(nullable = false, length = 32) private String salt;
    @Column(nullable = false) private Instant expiresAt;
    @Column(nullable = false) @Builder.Default private int attempts = 0;
}
