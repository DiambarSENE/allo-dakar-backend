package sn.diafoune.allo_dakar.services.impl;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import sn.diafoune.allo_dakar.entities.AuditLog;
import sn.diafoune.allo_dakar.entities.DriverProfile;
import sn.diafoune.allo_dakar.entities.DriverVerification;
import sn.diafoune.allo_dakar.entities.User;
import sn.diafoune.allo_dakar.entities.enums.DocumentType;
import sn.diafoune.allo_dakar.entities.enums.DriverVerificationStatus;
import sn.diafoune.allo_dakar.entities.enums.NotificationType;
import sn.diafoune.allo_dakar.entities.enums.RoleType;
import sn.diafoune.allo_dakar.entities.enums.VerificationWorkflowStatus;
import sn.diafoune.allo_dakar.exceptions.BadRequestException;
import sn.diafoune.allo_dakar.exceptions.ResourceNotFoundException;
import sn.diafoune.allo_dakar.mappers.DriverMapper;
import sn.diafoune.allo_dakar.repositories.AuditLogRepository;
import sn.diafoune.allo_dakar.repositories.DriverProfileRepository;
import sn.diafoune.allo_dakar.repositories.DriverVerificationRepository;
import sn.diafoune.allo_dakar.repositories.UserRepository;
import sn.diafoune.allo_dakar.security.keycloak.KeycloakAdminClient;
import sn.diafoune.allo_dakar.services.interfaces.DriverService;
import sn.diafoune.allo_dakar.services.interfaces.NotificationService;
import sn.diafoune.allo_dakar.services.interfaces.VerificationService;
import sn.diafoune.allo_dakar.web.dtos.verification.ReviewVerificationRequest;
import sn.diafoune.allo_dakar.web.dtos.verification.VerificationDocument;
import sn.diafoune.allo_dakar.web.dtos.verification.VerificationResponse;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class VerificationServiceImpl implements VerificationService {

    private static final long MAX_DOCUMENT_SIZE = 10L * 1024 * 1024;
    private static final List<String> ALLOWED_CONTENT_TYPES = List.of("image/jpeg", "image/png", "application/pdf");

    private final DriverVerificationRepository verificationRepository;
    private final DriverProfileRepository driverProfileRepository;
    private final UserRepository userRepository;
    private final DriverService driverService;
    private final DriverMapper driverMapper;
    private final AuditLogRepository auditLogRepository;
    private final NotificationService notificationService;
    private final KeycloakAdminClient keycloakAdminClient;

    @Override
    @Transactional
    public List<VerificationResponse> submit(UUID driverUserId,
                                              MultipartFile drivingLicense,
                                              MultipartFile vehicleRegistration,
                                              String drivingLicenseNumber,
                                              String vehicleRegistrationNumber) throws IOException {
        validateFile(drivingLicense, "permis de conduire");
        validateFile(vehicleRegistration, "carte grise");

        DriverProfile driver = driverService.getOrCreateForUser(driverUserId);

        // Une nouvelle soumission remplace le dossier en cours : les anciennes pièces restent
        // historisées, tandis que les deux nouvelles pièces constituent le nouveau dossier.
        UUID batchId = UUID.randomUUID();
        List<DriverVerification> documents = new ArrayList<>();
        documents.add(buildDocument(driver, batchId, DocumentType.DRIVING_LICENSE, drivingLicense,
                drivingLicenseNumber));
        documents.add(buildDocument(driver, batchId, DocumentType.VEHICLE_REGISTRATION, vehicleRegistration,
                vehicleRegistrationNumber));

        driver.setVerificationStatus(DriverVerificationStatus.UNDER_REVIEW);
        driverProfileRepository.save(driver);

        return verificationRepository.saveAll(documents).stream()
                .map(driverMapper::toResponse)
                .toList();
    }

    private DriverVerification buildDocument(DriverProfile driver, UUID batchId, DocumentType type,
                                              MultipartFile file, String documentNumber) throws IOException {
        return DriverVerification.builder()
                .driver(driver)
                .submissionBatchId(batchId)
                .documentType(type)
                .documentNumber(StringUtils.hasText(documentNumber) ? documentNumber.trim() : null)
                .documentData(file.getBytes())
                .documentFileName(StringUtils.cleanPath(file.getOriginalFilename() == null ? type.name() : file.getOriginalFilename()))
                .documentContentType(file.getContentType())
                .documentSize(file.getSize())
                .status(VerificationWorkflowStatus.SUBMITTED)
                .submittedAt(Instant.now())
                .build();
    }

    private void validateFile(MultipartFile file, String label) {
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("Le fichier du " + label + " est obligatoire.");
        }
        if (file.getSize() > MAX_DOCUMENT_SIZE) {
            throw new BadRequestException("Le " + label + " ne doit pas dépasser 10 Mo.");
        }
        String contentType = file.getContentType();
        if (contentType == null || !ALLOWED_CONTENT_TYPES.contains(contentType.toLowerCase())) {
            throw new BadRequestException("Le " + label + " doit être au format PDF, JPG ou PNG.");
        }
        // Le Content-Type est déclaré par le client (falsifiable) : on vérifie aussi la signature réelle du fichier.
        try (java.io.InputStream in = file.getInputStream()) {
            byte[] head = in.readNBytes(8);
            if (!matchesSignature(head, contentType.toLowerCase())) {
                throw new BadRequestException("Le contenu du " + label + " ne correspond pas à son format (PDF, JPG ou PNG).");
            }
        } catch (java.io.IOException ex) {
            throw new BadRequestException("Le " + label + " est illisible.");
        }
    }

    private static boolean matchesSignature(byte[] h, String contentType) {
        return switch (contentType) {
            case "application/pdf" -> h.length >= 4 && h[0] == '%' && h[1] == 'P' && h[2] == 'D' && h[3] == 'F';
            case "image/png" -> h.length >= 4 && (h[0] & 0xFF) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G';
            case "image/jpeg" -> h.length >= 3 && (h[0] & 0xFF) == 0xFF && (h[1] & 0xFF) == 0xD8 && (h[2] & 0xFF) == 0xFF;
            default -> false;
        };
    }

    @Override
    @Transactional(readOnly = true)
    public Page<VerificationResponse> listPending(Pageable pageable) {
        // L'admin doit pouvoir consulter l'historique complet du dossier, y compris les pièces
        // déjà approuvées ou rejetées. La DataTable frontend filtre/cherche ensuite localement.
        return verificationRepository.findAll(pageable).map(driverMapper::toResponse);
    }

    /**
     * Donne le rôle DRIVER dans Keycloak (source de vérité des rôles) à un conducteur dont les
     * documents sont tous approuvés. Sans cela, le rôle local est écrasé à la requête suivante
     * par la resynchronisation depuis le jeton et le conducteur reçoit « Accès refusé » à la
     * publication. Les autres rôles de l'utilisateur sont conservés. Si Keycloak échoue, la
     * transaction est annulée : l'approbation n'est pas enregistrée à moitié.
     * Le conducteur reçoit le nouveau rôle à son prochain rafraîchissement de jeton.
     */
    private void grantDriverRoleInKeycloak(User user) {
        Set<String> desired = user.getRoles().stream()
                .map(r -> r.getName().name())
                .collect(Collectors.toCollection(TreeSet::new));
        desired.add(RoleType.DRIVER.name());
        Set<String> managed = Arrays.stream(RoleType.values()).map(Enum::name).collect(Collectors.toSet());
        keycloakAdminClient.syncRealmRoles(user.getKeycloakId(), desired, managed);
    }

    @Override
    @Transactional
    public VerificationResponse approve(UUID verificationId, UUID adminId, ReviewVerificationRequest request) {
        DriverVerification verification = getEntity(verificationId);
        verification.setStatus(VerificationWorkflowStatus.APPROVED);
        verification.setReviewedAt(Instant.now());
        verification.setReviewedBy(getAdmin(adminId));
        verification.setComment(request.comment());

        DriverProfile driver = verification.getDriver();
        driver.setVerificationStatus(allRequiredDocumentsApproved(driver)
                ? DriverVerificationStatus.VERIFIED
                : DriverVerificationStatus.UNDER_REVIEW);
        driverProfileRepository.save(driver);
        verificationRepository.save(verification);

        audit(adminId, verification.getId(), "DRIVER_VERIFICATION_APPROVED");
        if (driver.getVerificationStatus() == DriverVerificationStatus.VERIFIED) {
            grantDriverRoleInKeycloak(driver.getUser());
            notificationService.notify(driver.getUser(), NotificationType.DRIVER_VERIFIED,
                    "Vérification approuvée", "Votre permis et votre carte grise ont été vérifiés. Vous pouvez publier des trajets.");
        }
        return driverMapper.toResponse(verification);
    }

    private boolean allRequiredDocumentsApproved(DriverProfile driver) {
        var docs = verificationRepository.findByDriverId(driver.getId());
        // Le contrôle porte sur le dernier dossier soumis, afin qu'une ancienne pièce approuvée
        // ne puisse pas être combinée avec une nouvelle pièce d'un autre dossier.
        UUID latestBatch = docs.stream()
                .filter(v -> v.getSubmissionBatchId() != null)
                .max(java.util.Comparator.comparing(DriverVerification::getSubmittedAt))
                .map(DriverVerification::getSubmissionBatchId)
                .orElse(null);
        if (latestBatch == null) return false;
        return docs.stream().anyMatch(v -> latestBatch.equals(v.getSubmissionBatchId())
                        && v.getDocumentType() == DocumentType.DRIVING_LICENSE
                        && v.getStatus() == VerificationWorkflowStatus.APPROVED)
                && docs.stream().anyMatch(v -> latestBatch.equals(v.getSubmissionBatchId())
                        && v.getDocumentType() == DocumentType.VEHICLE_REGISTRATION
                        && v.getStatus() == VerificationWorkflowStatus.APPROVED);
    }

    @Override
    @Transactional
    public VerificationResponse reject(UUID verificationId, UUID adminId, ReviewVerificationRequest request) {
        DriverVerification verification = getEntity(verificationId);
        verification.setStatus(VerificationWorkflowStatus.REJECTED);
        verification.setReviewedAt(Instant.now());
        verification.setReviewedBy(getAdmin(adminId));
        verification.setRejectionReason(request.rejectionReason());

        DriverProfile driver = verification.getDriver();
        driver.setVerificationStatus(DriverVerificationStatus.REJECTED);
        driverProfileRepository.save(driver);
        verificationRepository.save(verification);

        audit(adminId, verification.getId(), "DRIVER_VERIFICATION_REJECTED");
        notificationService.notify(driver.getUser(), NotificationType.DRIVER_VERIFICATION_REJECTED,
                "Vérification refusée", "Votre document " + verification.getDocumentType() + " a été refusé : " + request.rejectionReason());
        return driverMapper.toResponse(verification);
    }

    @Override
    @Transactional
    public VerificationResponse requireMoreInformation(UUID verificationId, UUID adminId, ReviewVerificationRequest request) {
        DriverVerification verification = getEntity(verificationId);
        verification.setStatus(VerificationWorkflowStatus.REQUIRES_MORE_INFORMATION);
        verification.setReviewedAt(Instant.now());
        verification.setReviewedBy(getAdmin(adminId));
        verification.setComment(request.comment());

        DriverProfile driver = verification.getDriver();
        driver.setVerificationStatus(DriverVerificationStatus.REQUIRES_MORE_INFORMATION);
        driverProfileRepository.save(driver);
        verificationRepository.save(verification);

        audit(adminId, verification.getId(), "DRIVER_VERIFICATION_MORE_INFO_REQUESTED");
        return driverMapper.toResponse(verification);
    }

    @Override
    @Transactional(readOnly = true)
    public VerificationWorkflowStatus statusOf(UUID verificationId) {
        return getEntity(verificationId).getStatus();
    }

    @Override
    @Transactional(readOnly = true)
    public VerificationDocument getDocument(UUID verificationId) {
        DriverVerification verification = getEntity(verificationId);
        return new VerificationDocument(
                verification.getId(),
                verification.getDriver().getId(),
                verification.getDocumentFileName(),
                verification.getDocumentContentType(),
                verification.getDocumentData());
    }

    private DriverVerification getEntity(UUID id) {
        return verificationRepository.findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of("DriverVerification", id));
    }

    private User getAdmin(UUID adminId) {
        return userRepository.findById(adminId)
                .orElseThrow(() -> ResourceNotFoundException.of("User", adminId));
    }

    private void audit(UUID actorId, UUID entityId, String action) {
        auditLogRepository.save(AuditLog.builder()
                .actor(getAdmin(actorId))
                .entityType("DriverVerification")
                .entityId(entityId)
                .action(action)
                .build());
    }
}
