package sn.diafoune.allo_dakar.web.dtos.booking;

import java.util.UUID;

/** Identité et contact d'une des deux parties d'une réservation (passager ou conducteur) — vue équipe uniquement. */
public record PartyInfo(UUID id, String firstName, String lastName, String phone, String email) {
}
