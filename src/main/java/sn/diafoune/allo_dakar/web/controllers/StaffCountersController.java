package sn.diafoune.allo_dakar.web.controllers;

import lombok.RequiredArgsConstructor;
import sn.diafoune.allo_dakar.repositories.BookingRepository;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import sn.diafoune.allo_dakar.commons.utils.SecurityUtils;
import sn.diafoune.allo_dakar.entities.enums.DisputeStatus;
import sn.diafoune.allo_dakar.entities.enums.ReportStatus;
import sn.diafoune.allo_dakar.entities.enums.VerificationWorkflowStatus;
import sn.diafoune.allo_dakar.repositories.DisputeRepository;
import sn.diafoune.allo_dakar.repositories.DriverVerificationRepository;
import sn.diafoune.allo_dakar.repositories.ReportRepository;
import sn.diafoune.allo_dakar.repositories.SupportMessageRepository;
import sn.diafoune.allo_dakar.web.dtos.common.ApiResponse;
import sn.diafoune.allo_dakar.web.dtos.staff.StaffCountersResponse;

import java.util.EnumSet;

/**
 * Compteurs affichés en pastilles dans la navigation mobile de l'équipe (voir SecurityConfig :
 * /api/v1/staff/** est ouvert à ADMIN, CUSTOMER_SERVICE et MODERATOR). Chaque rôle ne reçoit que
 * les compteurs de son périmètre.
 */
@RestController
@RequestMapping("/api/v1/staff")
@RequiredArgsConstructor
public class StaffCountersController {

    private final ReportRepository reportRepository;
    private final DriverVerificationRepository verificationRepository;
    private final DisputeRepository disputeRepository;
    private final SupportMessageRepository supportMessageRepository;
    private final BookingRepository bookingRepository;

    @GetMapping("/counters")
    @Transactional(readOnly = true)
    public ApiResponse<StaffCountersResponse> counters() {
        boolean admin = SecurityUtils.hasRole("ADMIN");
        boolean moderation = admin || SecurityUtils.hasRole("MODERATOR");
        boolean support = admin || SecurityUtils.hasRole("CUSTOMER_SERVICE");

        Long reports = moderation
                ? reportRepository.countByStatusIn(EnumSet.of(ReportStatus.OPEN, ReportStatus.UNDER_REVIEW)) : null;
        Long verifications = admin
                ? verificationRepository.countDriversByStatusIn(
                        EnumSet.of(VerificationWorkflowStatus.SUBMITTED, VerificationWorkflowStatus.UNDER_REVIEW)) : null;
        Long disputes = support
                ? disputeRepository.countByStatusIn(EnumSet.of(DisputeStatus.OPEN, DisputeStatus.UNDER_REVIEW)) : null;
        Long messages = support ? supportMessageRepository.countUsersAwaitingReply() + supportMessageRepository.countGuestsToCall() : null;

        Long refunds = support
                ? bookingRepository.countByRefundAmountGreaterThanAndRefundedAtIsNull(java.math.BigDecimal.ZERO) : null;

        return ApiResponse.of("Compteurs récupérés", new StaffCountersResponse(reports, verifications, disputes, messages, refunds));
    }
}
