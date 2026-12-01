package sn.diafoune.allo_dakar.web.dtos.verification;

import java.util.UUID;

public record VerificationDocument(UUID id, UUID driverId, String fileName, String contentType, byte[] data) {
}
