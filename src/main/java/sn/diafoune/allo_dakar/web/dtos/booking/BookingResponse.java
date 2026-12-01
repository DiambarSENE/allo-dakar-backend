package sn.diafoune.allo_dakar.web.dtos.booking;

import sn.diafoune.allo_dakar.entities.enums.BookingStatus;
import sn.diafoune.allo_dakar.entities.enums.PaymentStatus;
import sn.diafoune.allo_dakar.web.dtos.trip.TripSummaryResponse;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record BookingResponse(
        UUID id,
        String bookingReference,
        TripSummaryResponse trip,
        UUID passengerId,
        int numberOfSeats,
        BigDecimal unitPrice,
        BigDecimal reservationFee,
        BigDecimal totalAmount,
        BigDecimal refundAmount,
        Instant refundedAt,
        BookingStatus status,
        PaymentStatus paymentStatus,
        Instant bookedAt,
        Instant confirmedAt,
        Instant cancelledAt,
        /** Coordonnées de l'autre partie : renseignées seulement une fois la réservation CONFIRMED / COMPLETED. */
        String driverPhone,
        String passengerPhone,
        /** Identité complète du passager et du conducteur : renseignée uniquement pour l'équipe (admin, service client). */
        PartyInfo passenger,
        PartyInfo driver
) {
}
