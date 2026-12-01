package sn.diafoune.allo_dakar.web.dtos.vehicle;

import sn.diafoune.allo_dakar.entities.enums.VehicleStatus;
import sn.diafoune.allo_dakar.entities.enums.VehicleType;

import java.time.Instant;
import java.util.UUID;

/** Vue administrateur d'un véhicule : fiche + propriétaire. */
public record AdminVehicleResponse(
        UUID id,
        String brand,
        String model,
        String registrationNumber,
        String color,
        Integer year,
        int numberOfSeats,
        VehicleType vehicleType,
        VehicleStatus status,
        UUID ownerId,
        String ownerName,
        String ownerEmail,
        String ownerPhone,
        Instant createdAt
) {
}
