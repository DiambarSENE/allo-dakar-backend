package sn.diafoune.allo_dakar.services.interfaces;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.web.multipart.MultipartFile;
import sn.diafoune.allo_dakar.entities.enums.VerificationWorkflowStatus;
import sn.diafoune.allo_dakar.web.dtos.verification.ReviewVerificationRequest;
import sn.diafoune.allo_dakar.web.dtos.verification.VerificationDocument;
import sn.diafoune.allo_dakar.web.dtos.verification.VerificationResponse;

import java.io.IOException;
import java.util.UUID;

public interface VerificationService {

    java.util.List<VerificationResponse> submit(UUID driverUserId,
                                                 MultipartFile drivingLicense,
                                                 MultipartFile vehicleRegistration,
                                                 String drivingLicenseNumber,
                                                 String vehicleRegistrationNumber) throws IOException;

    Page<VerificationResponse> listPending(Pageable pageable);

    VerificationResponse approve(UUID verificationId, UUID adminId, ReviewVerificationRequest request);

    VerificationResponse reject(UUID verificationId, UUID adminId, ReviewVerificationRequest request);

    VerificationResponse requireMoreInformation(UUID verificationId, UUID adminId, ReviewVerificationRequest request);

    VerificationWorkflowStatus statusOf(UUID verificationId);

    VerificationDocument getDocument(UUID verificationId);
}
