package sn.diafoune.allo_dakar.web.dtos.dashboard;

/** Statistiques synthétiques destinées aux tableaux de bord du personnel. */
public record DashboardStatsResponse(
        long driversCount,
        long passengersCount
) {
}
