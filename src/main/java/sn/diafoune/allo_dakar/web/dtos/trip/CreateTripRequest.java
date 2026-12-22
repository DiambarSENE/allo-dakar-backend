package sn.diafoune.allo_dakar.web.dtos.trip;

import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import sn.diafoune.allo_dakar.entities.enums.PaymentMethod;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

public record CreateTripRequest(
        @NotNull UUID vehicleId,
        @NotBlank String departureCity,
        @NotBlank(message = "L'adresse de départ est obligatoire") String departureAddress,
        Double departureLatitude,
        Double departureLongitude,
        @NotBlank String destinationCity,
        @NotBlank(message = "L'adresse d'arrivée est obligatoire") String destinationAddress,
        Double destinationLatitude,
        Double destinationLongitude,
        @NotNull @Future LocalDate departureDate,
        @NotNull LocalTime departureTime,
        String meetingPoint,
        @NotNull @PositiveOrZero BigDecimal pricePerSeat,
        @NotNull @Positive Integer totalSeats,
        String description,
        String rules,
        /**
         * Moyens de paiement acceptés (CASH, WAVE, ORANGE_MONEY). Absent : Wave et Orange Money.
         * Une liste vide est refusée : il faut en choisir au moins un.
         */
        List<PaymentMethod> acceptedPaymentMethods
) {
}
