package sn.diafoune.allo_dakar.web.dtos.refund;

import jakarta.validation.constraints.Size;

/** Référence de la transaction de remboursement (facultative mais conseillée pour le suivi). */
public record MarkRefundedRequest(@Size(max = 100) String reference) {}
