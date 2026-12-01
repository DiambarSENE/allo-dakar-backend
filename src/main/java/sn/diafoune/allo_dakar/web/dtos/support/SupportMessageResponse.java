package sn.diafoune.allo_dakar.web.dtos.support;

import java.time.Instant;
import java.util.UUID;

public record SupportMessageResponse(UUID id, UUID userId, String phoneNumber, String message,
                                     boolean fromStaff, Instant createdAt, boolean handled) {}
