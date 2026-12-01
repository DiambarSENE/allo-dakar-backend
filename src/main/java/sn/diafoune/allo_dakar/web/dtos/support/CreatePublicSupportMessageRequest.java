package sn.diafoune.allo_dakar.web.dtos.support;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** Message envoyé depuis le chat flottant par un visiteur non connecté : le téléphone est obligatoire. */
public record CreatePublicSupportMessageRequest(
    @NotBlank @Pattern(regexp = "^[+0-9() .-]{7,30}$", message = "Numéro de téléphone invalide") String phoneNumber,
    @NotBlank @Size(max = 2000) String message
) {}
