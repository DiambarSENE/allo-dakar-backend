package sn.diafoune.allo_dakar.commons.configs;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Politique d'annulation d'une réservation PAYÉE par le passager :
 * annulation possible jusqu'à {@code windowHours} heures avant le départ, avec remboursement de
 * {@code refundPercent} % du PRIX DU TRAJET. Les frais de réservation ne sont jamais remboursés
 * (sauf annulation par le conducteur ou par l'équipe : tout est alors remboursé).
 */
@ConfigurationProperties(prefix = "app.cancellation")
public record CancellationProperties(
        @DefaultValue("24") int windowHours,
        @DefaultValue("50") int refundPercent
) {
}
