package sn.diafoune.allo_dakar.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
import sn.diafoune.allo_dakar.entities.enums.DevicePlatform;

import java.time.Instant;

/**
 * Appareil depuis lequel un utilisateur utilise l'application (modèle, système, version de l'appli,
 * dernière adresse IP). Une ligne par couple (utilisateur, installation) ; voir V28.
 */
@Getter
@Setter
@Entity
@Table(name = "user_devices")
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(callSuper = true)
public class UserDevice extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    /** Identifiant aléatoire généré par l'application à l'installation (pas un identifiant matériel). */
    @Column(name = "install_id", nullable = false, length = 64)
    private String installId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private DevicePlatform platform;

    @Column(length = 80)
    private String brand;

    @Column(length = 120)
    private String model;

    @Column(name = "os_version", length = 60)
    private String osVersion;

    @Column(name = "app_version", length = 30)
    private String appVersion;

    @Column(length = 20)
    private String locale;

    @Column(name = "last_ip", length = 45)
    private String lastIp;

    @Column(name = "first_seen_at", nullable = false)
    private Instant firstSeenAt;

    @Column(name = "last_seen_at", nullable = false)
    private Instant lastSeenAt;
}
