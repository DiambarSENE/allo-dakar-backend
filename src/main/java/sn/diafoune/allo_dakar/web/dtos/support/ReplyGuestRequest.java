package sn.diafoune.allo_dakar.web.dtos.support;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Réponse par SMS à un visiteur sans compte (300 caractères max : une seule limite de SMS côté fournisseur). */
public record ReplyGuestRequest(@NotBlank String phoneNumber, @NotBlank @Size(max = 280) String message) {}
