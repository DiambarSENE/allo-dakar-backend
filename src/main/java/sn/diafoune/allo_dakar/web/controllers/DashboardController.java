package sn.diafoune.allo_dakar.web.controllers;

import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import sn.diafoune.allo_dakar.services.interfaces.DashboardService;
import sn.diafoune.allo_dakar.web.dtos.common.ApiResponse;
import sn.diafoune.allo_dakar.web.dtos.dashboard.DashboardStatsResponse;

/**
 * Endpoint commun aux tableaux de bord du personnel : aucune duplication entre ADMIN
 * et CUSTOMER_SERVICE. Les permissions sont identiques pour cette statistique agrégée.
 */
@RestController
@RequestMapping("/api/v1/dashboard")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboardService;

    @GetMapping("/stats")
    @PreAuthorize("hasAnyRole('ADMIN', 'CUSTOMER_SERVICE')")
    public ApiResponse<DashboardStatsResponse> stats() {
        return ApiResponse.of("Statistiques du tableau de bord récupérées", dashboardService.getStats());
    }
}
