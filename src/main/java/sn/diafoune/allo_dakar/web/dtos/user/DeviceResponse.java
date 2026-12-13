package sn.diafoune.allo_dakar.web.dtos.user;

import sn.diafoune.allo_dakar.entities.enums.DevicePlatform;

import java.time.Instant;
import java.util.UUID;

public record DeviceResponse(
        UUID id,
        UUID userId,
        String installId,
        DevicePlatform platform,
        String brand,
        String model,
        String osVersion,
        String appVersion,
        String locale,
        String lastIp,
        Instant firstSeenAt,
        Instant lastSeenAt
) {
}
