package sn.diafoune.allo_dakar.web.controllers;

import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import sn.diafoune.allo_dakar.commons.utils.PaginationUtils;
import sn.diafoune.allo_dakar.commons.utils.SecurityUtils;
import sn.diafoune.allo_dakar.services.interfaces.ReportService;
import sn.diafoune.allo_dakar.services.interfaces.ReviewService;
import sn.diafoune.allo_dakar.web.dtos.common.ApiResponse;
import sn.diafoune.allo_dakar.web.dtos.common.PagedResponse;
import sn.diafoune.allo_dakar.web.dtos.report.ReportResponse;
import sn.diafoune.allo_dakar.web.dtos.report.ResolveReportRequest;
import sn.diafoune.allo_dakar.web.dtos.review.ReviewResponse;

import java.util.UUID;

/**
 * Modération des contenus (signalements et avis), accessible aux rôles MODERATOR et ADMIN
 * (voir SecurityConfig : /api/v1/moderation/**). Les routes /api/v1/admin/** restent réservées à ADMIN.
 */
@RestController
@RequestMapping("/api/v1/moderation")
@RequiredArgsConstructor
public class ModerationController {

    private final ReportService reportService;
    private final ReviewService reviewService;

    @GetMapping("/reports")
    public PagedResponse<ReportResponse> reports(@RequestParam(required = false) Integer page,
                                                   @RequestParam(required = false) Integer size) {
        return PagedResponse.of("Signalements récupérés",
                reportService.listAll(PaginationUtils.of(page, size, "createdAt", "desc")));
    }

    @PostMapping("/reports/{id}/resolve")
    public ApiResponse<ReportResponse> resolve(@PathVariable UUID id, @RequestBody(required = false) ResolveReportRequest request) {
        String resolution = request != null ? request.resolution() : null;
        return ApiResponse.of("Signalement résolu", reportService.handle(id, SecurityUtils.currentUserId(), resolution, true));
    }

    @PostMapping("/reports/{id}/reject")
    public ApiResponse<ReportResponse> reject(@PathVariable UUID id, @RequestBody(required = false) ResolveReportRequest request) {
        String resolution = request != null ? request.resolution() : null;
        return ApiResponse.of("Signalement rejeté", reportService.handle(id, SecurityUtils.currentUserId(), resolution, false));
    }

    @GetMapping("/reviews")
    public PagedResponse<ReviewResponse> reviews(@RequestParam(required = false) Integer page,
                                                   @RequestParam(required = false) Integer size) {
        return PagedResponse.of("Avis récupérés",
                reviewService.listAll(PaginationUtils.of(page, size, "createdAt", "desc")));
    }

    @PostMapping("/reviews/{id}/moderate")
    public ApiResponse<Void> moderate(@PathVariable UUID id, @RequestParam boolean hide) {
        reviewService.moderate(id, SecurityUtils.currentUserId(), hide);
        return ApiResponse.ok(hide ? "Avis masqué" : "Avis republié");
    }
}
