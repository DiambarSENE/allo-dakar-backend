package sn.diafoune.allo_dakar.commons.configs;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Expiration des réservations non payées : une réservation PENDING garde ses places pendant
 * {@code pendingMinutes} minutes, puis elle passe à EXPIRED et les places sont libérées.
 *
 * @param enabled        désactive entièrement la tâche (utile en test)
 * @param pendingMinutes durée pendant laquelle une réservation peut rester en attente de paiement
 */
@ConfigurationProperties(prefix = "app.booking-expiry")
public record BookingExpiryProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("15") int pendingMinutes
) {
}
