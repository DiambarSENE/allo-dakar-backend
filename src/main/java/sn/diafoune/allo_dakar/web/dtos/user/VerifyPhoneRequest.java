package sn.diafoune.allo_dakar.web.dtos.user;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record VerifyPhoneRequest(@NotBlank @Pattern(regexp = "^\\d{6}$", message = "Le code comporte 6 chiffres") String code) {}
