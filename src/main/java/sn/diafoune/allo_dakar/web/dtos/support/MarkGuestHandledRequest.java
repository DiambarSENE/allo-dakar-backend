package sn.diafoune.allo_dakar.web.dtos.support;

import jakarta.validation.constraints.NotBlank;

public record MarkGuestHandledRequest(@NotBlank String phoneNumber) {}
