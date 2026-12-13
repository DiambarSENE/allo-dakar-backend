package sn.diafoune.allo_dakar.web.dtos.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import sn.diafoune.allo_dakar.entities.enums.DevicePlatform;

/** Informations envoyées par l'application après la connexion (POST /users/me/devices). */
public record RegisterDeviceRequest(
        @NotBlank @Pattern(regexp = "^[A-Za-z0-9-]{8,64}$", message = "Identifiant d'installation invalide") String installId,
        @NotNull DevicePlatform platform,
        @Size(max = 80) String brand,
        @Size(max = 120) String model,
        @Size(max = 60) String osVersion,
        @Size(max = 30) String appVersion,
        @Size(max = 20) String locale
) {
}
