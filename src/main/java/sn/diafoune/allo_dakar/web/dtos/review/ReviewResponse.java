package sn.diafoune.allo_dakar.web.dtos.review;

import sn.diafoune.allo_dakar.entities.enums.ReviewStatus;

import java.time.Instant;
import java.util.UUID;

public record ReviewResponse(
        UUID id,
        UUID tripId,
        UUID authorId,
        String authorFullName,
        UUID targetUserId,
        String targetUserFullName,
        int rating,
        String comment,
        ReviewStatus status,
        Instant createdAt,
        /** Version de la photo de l'auteur (null = pas de photo). */
        Long authorPhotoVersion
) {
}
