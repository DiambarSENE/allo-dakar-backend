package sn.diafoune.allo_dakar.web.dtos.trip;

import sn.diafoune.allo_dakar.entities.enums.BookingStatus;

import java.util.UUID;

/**
 * Passager d'un trajet.
 * Le téléphone n'est renseigné que pour ADMIN/CUSTOMER_SERVICE ; le conducteur
 * reçoit uniquement les informations nécessaires à la gestion de son trajet.
 */
public record TripPassengerResponse(
        UUID bookingId,
        UUID passengerId,
        String firstName,
        String lastName,
        String phone,
        int numberOfSeats,
        BookingStatus bookingStatus
) {
}
