package sn.diafoune.allo_dakar.web.dtos.support;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateSupportMessageRequest(
    /** Facultatif : un utilisateur connecté n'a pas à le saisir (le numéro du profil est utilisé s'il existe). */
    @Pattern(regexp = "^[+0-9() .-]{7,30}$", message = "Numéro de téléphone invalide") String phoneNumber,
    @NotBlank @Size(max = 2000) String message
) {}
