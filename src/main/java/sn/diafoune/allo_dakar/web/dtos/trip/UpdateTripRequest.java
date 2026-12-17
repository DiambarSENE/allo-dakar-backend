package sn.diafoune.allo_dakar.web.dtos.trip;

import sn.diafoune.allo_dakar.entities.enums.PaymentMethod;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/** Modification autorisée uniquement tant que le trajet est DRAFT ou PUBLISHED sans réservation confirmée. */
public record UpdateTripRequest(
        String departureAddress,
        String destinationAddress,
        LocalDate departureDate,
        LocalTime departureTime,
        String meetingPoint,
        BigDecimal pricePerSeat,
        String description,
        String rules,
        List<PaymentMethod> acceptedPaymentMethods
) {
}
