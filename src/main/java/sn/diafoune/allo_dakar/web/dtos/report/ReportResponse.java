package sn.diafoune.allo_dakar.web.dtos.report;

import sn.diafoune.allo_dakar.entities.enums.ReportReason;
import sn.diafoune.allo_dakar.entities.enums.ReportStatus;

import java.time.Instant;
import java.util.UUID;

public record ReportResponse(
        UUID id,
        UUID reporterId,
        String reporterName,
        UUID reportedUserId,
        String reportedUserName,
        UUID tripId,
        UUID bookingId,
        UUID reviewId,
        ReportReason reason,
        String description,
        ReportStatus status,
        String resolution,
        Instant createdAt,
        Instant resolvedAt
) {
}
