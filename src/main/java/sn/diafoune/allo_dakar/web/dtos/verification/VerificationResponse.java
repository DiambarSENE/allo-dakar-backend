package sn.diafoune.allo_dakar.web.dtos.verification;

import sn.diafoune.allo_dakar.entities.enums.DocumentType;
import sn.diafoune.allo_dakar.entities.enums.VerificationWorkflowStatus;

import java.time.Instant;
import java.util.UUID;

public record VerificationResponse(
        UUID id,
        UUID driverId,
        String driverFullName,
        String driverEmail,
        String driverPhone,
        String licenseNumber,
        UUID submissionBatchId,
        DocumentType documentType,
        String documentNumber,
        String documentFileName,
        String documentContentType,
        Long documentSize,
        VerificationWorkflowStatus status,
        Instant submittedAt,
        Instant reviewedAt,
        String rejectionReason,
        String comment
) {
}
