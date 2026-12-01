package sn.diafoune.allo_dakar.web.dtos.user;

import sn.diafoune.allo_dakar.entities.enums.UserStatus;

import java.time.LocalDate;
import java.util.Set;
import java.util.UUID;

public record UserResponse(
        UUID id,
        String firstName,
        String lastName,
        String email,
        String phone,
        LocalDate dateOfBirth,
        String profilePicture,
        String region,
        boolean hasPhoto,
        /** Version de la photo (horodatage) : sert à rafraîchir le cache du navigateur ; null si pas de photo. */
        Long photoVersion,
        UserStatus status,
        boolean emailVerified,
        boolean phoneVerified,
        Set<String> roles
) {
}
