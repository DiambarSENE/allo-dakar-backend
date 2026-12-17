package sn.diafoune.allo_dakar.web.dtos.trip;

import sn.diafoune.allo_dakar.entities.enums.PaymentMethod;
import sn.diafoune.allo_dakar.entities.enums.TripStatus;
import sn.diafoune.allo_dakar.web.dtos.vehicle.VehicleResponse;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

public record TripResponse(
        UUID id,
        /** ID du compte utilisateur (User) du conducteur — PAS celui de son DriverProfile interne. */
        UUID driverId,
        String driverFullName,
        VehicleResponse vehicle,
        String departureCity,
        String departureAddress,
        String destinationCity,
        String destinationAddress,
        LocalDate departureDate,
        LocalTime departureTime,
        String meetingPoint,
        BigDecimal pricePerSeat,
        int availableSeats,
        int totalSeats,
        String description,
        String rules,
        TripStatus status,
        Instant publishedAt,
        /** Version de la photo du conducteur (null = pas de photo). */
        Long driverPhotoVersion,
        /** Moyens de paiement acceptés par le conducteur (CASH, WAVE, ORANGE_MONEY). */
        List<PaymentMethod> acceptedPaymentMethods,
        /** Note moyenne du conducteur (sur 5) ; null tant qu'il n'a reçu aucun avis. */
        BigDecimal driverRating,
        /** Nombre d'avis publiés sur le conducteur. */
        int driverReviewCount
) {
}
