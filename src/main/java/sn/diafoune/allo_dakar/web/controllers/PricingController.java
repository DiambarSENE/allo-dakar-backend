package sn.diafoune.allo_dakar.web.controllers;

import lombok.RequiredArgsConstructor;
import sn.diafoune.allo_dakar.commons.configs.CancellationProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import sn.diafoune.allo_dakar.commons.configs.BusinessRuleProperties;
import sn.diafoune.allo_dakar.web.dtos.common.ApiResponse;
import sn.diafoune.allo_dakar.web.dtos.pricing.PricingResponse;

/** Endpoint public (voir PUBLIC_GET_ENDPOINTS) : frais de réservation facturés par réservation. */
@RestController
@RequestMapping("/api/v1/pricing")
@RequiredArgsConstructor
public class PricingController {

    private final BusinessRuleProperties businessRuleProperties;
    private final CancellationProperties cancellationProperties;
    private final sn.diafoune.allo_dakar.services.phone.PhoneVerificationService phoneVerificationService;

    @GetMapping
    public ApiResponse<PricingResponse> pricing() {
        return ApiResponse.of("Tarification récupérée",
                new PricingResponse(businessRuleProperties.bookingFee(), "FCFA",
                        cancellationProperties.windowHours(), cancellationProperties.refundPercent(),
                        phoneVerificationService.isEnforced()));
    }
}
