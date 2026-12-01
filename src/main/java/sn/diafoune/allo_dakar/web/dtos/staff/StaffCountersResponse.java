package sn.diafoune.allo_dakar.web.dtos.staff;

/**
 * Éléments en attente de traitement, pour les pastilles de la navigation de l'équipe.
 * Un champ vaut null quand le rôle de l'appelant n'a pas accès à cette catégorie.
 */
public record StaffCountersResponse(
        Long openReports,
        Long pendingVerifications,
        Long openDisputes,
        Long supportAwaitingReply,
        Long refundsDue
) {
}
