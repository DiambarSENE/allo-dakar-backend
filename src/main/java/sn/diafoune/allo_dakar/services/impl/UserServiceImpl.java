package sn.diafoune.allo_dakar.services.impl;

import lombok.RequiredArgsConstructor;
import sn.diafoune.allo_dakar.exceptions.ErrorCode;
import sn.diafoune.allo_dakar.exceptions.ConflictException;
import sn.diafoune.allo_dakar.commons.configs.SmsProperties;
import sn.diafoune.allo_dakar.commons.utils.PhoneNumbers;
import java.time.Instant;
import sn.diafoune.allo_dakar.commons.utils.SenegalRegions;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.diafoune.allo_dakar.entities.AuditLog;
import sn.diafoune.allo_dakar.entities.Role;
import sn.diafoune.allo_dakar.entities.enums.RoleType;
import sn.diafoune.allo_dakar.exceptions.BadRequestException;
import sn.diafoune.allo_dakar.repositories.RoleRepository;
import sn.diafoune.allo_dakar.repositories.BookingRepository;
import sn.diafoune.allo_dakar.repositories.TripRepository;
import sn.diafoune.allo_dakar.repositories.UserDeviceRepository;
import sn.diafoune.allo_dakar.repositories.NotificationRepository;
import sn.diafoune.allo_dakar.repositories.PhoneVerificationRepository;
import sn.diafoune.allo_dakar.repositories.SupportMessageRepository;
import sn.diafoune.allo_dakar.entities.enums.BookingStatus;
import sn.diafoune.allo_dakar.entities.enums.TripStatus;
import sn.diafoune.allo_dakar.entities.User;
import sn.diafoune.allo_dakar.entities.enums.UserStatus;
import sn.diafoune.allo_dakar.exceptions.ResourceNotFoundException;
import sn.diafoune.allo_dakar.mappers.UserMapper;
import sn.diafoune.allo_dakar.repositories.AuditLogRepository;
import sn.diafoune.allo_dakar.repositories.UserRepository;
import sn.diafoune.allo_dakar.security.keycloak.KeycloakAdminClient;
import sn.diafoune.allo_dakar.services.interfaces.UserService;
import sn.diafoune.allo_dakar.web.dtos.user.UpdateUserRequest;
import sn.diafoune.allo_dakar.web.dtos.user.UserResponse;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

    private final UserRepository userRepository;
    private final SmsProperties smsProperties;
    private final UserMapper userMapper;
    private final AuditLogRepository auditLogRepository;
    private final KeycloakAdminClient keycloakAdminClient;
    private final RoleRepository roleRepository;
    private final BookingRepository bookingRepository;
    private final TripRepository tripRepository;
    private final UserDeviceRepository userDeviceRepository;
    private final NotificationRepository notificationRepository;
    private final PhoneVerificationRepository phoneVerificationRepository;
    private final SupportMessageRepository supportMessageRepository;

    @Override
    public User getEntityById(UUID id) {
        return userRepository.findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of("User", id));
    }

    @Override
    public UserResponse getById(UUID id) {
        return userMapper.toResponse(getEntityById(id));
    }

    @Override
    public org.springframework.data.domain.Page<UserResponse> search(String search, org.springframework.data.domain.Pageable pageable) {
        org.springframework.data.domain.Page<User> page = (search == null || search.isBlank())
                ? userRepository.findAll(pageable)
                : userRepository.search(search.trim(), pageable);
        return page.map(userMapper::toResponse);
    }

    @Override
    @Transactional
    public UserResponse updateMe(UUID userId, UpdateUserRequest request) {
        User user = getEntityById(userId);
        if (request.firstName() != null) user.setFirstName(request.firstName());
        if (request.lastName() != null) user.setLastName(request.lastName());
        if (request.phone() != null) {
            // Numéro obligatoire (jamais vide) et normalisé en E.164 : indispensable aux SMS et à l'unicité.
            String phone = PhoneNumbers.normalize(request.phone(), smsProperties.defaultCountryCode());
            if (phone == null) {
                throw new BadRequestException("Numéro de téléphone invalide (ex. : 77 123 45 67)");
            }
            if (!phone.equals(user.getPhone())) {
                if (userRepository.existsByPhone(phone)) {
                    throw new ConflictException(ErrorCode.CONFLICT, "Ce numéro de téléphone est déjà utilisé par un autre compte");
                }
                user.setPhone(phone);
                user.setPhoneVerified(false); // un nouveau numéro doit être revérifié par SMS
            }
        }
        if (request.dateOfBirth() != null) user.setDateOfBirth(request.dateOfBirth());
        if (request.profilePicture() != null) user.setProfilePicture(request.profilePicture());
        if (request.region() != null) {
            String region = request.region().trim();
            if (!region.isEmpty() && !SenegalRegions.ALL.contains(region)) {
                throw new BadRequestException("Région inconnue : choisissez l'une des 14 régions du Sénégal");
            }
            user.setRegion(region.isEmpty() ? null : region);
        }
        return userMapper.toResponse(userRepository.save(user));
    }

    /** Photo de profil : JPEG, PNG ou WebP, 2 Mo maximum, signature du fichier vérifiée (le type déclaré est falsifiable). */
    @Override
    @Transactional
    public UserResponse uploadPhoto(UUID userId, org.springframework.web.multipart.MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BadRequestException("Aucune photo reçue");
        }
        if (file.getSize() > MAX_PHOTO_BYTES) {
            throw new BadRequestException("La photo ne doit pas dépasser 2 Mo");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (java.io.IOException ex) {
            throw new BadRequestException("La photo est illisible");
        }
        String type = detectImageType(bytes);
        if (type == null) {
            throw new BadRequestException("La photo doit être au format JPG, PNG ou WebP");
        }
        getEntityById(userId);
        userRepository.updatePhoto(userId, bytes, type, Instant.now());
        return userMapper.toResponse(getEntityById(userId));
    }

    @Override
    @Transactional
    public UserResponse removePhoto(UUID userId) {
        getEntityById(userId);
        userRepository.clearPhoto(userId);
        return userMapper.toResponse(getEntityById(userId));
    }

    @Override
    @Transactional(readOnly = true)
    public UserPhoto getPhoto(UUID userId) {
        User user = getEntityById(userId);
        if (user.getPhotoUpdatedAt() == null) {
            throw ResourceNotFoundException.of("Photo", userId);
        }
        byte[] bytes = userRepository.findPhotoBytes(userId);
        if (bytes == null) {
            throw ResourceNotFoundException.of("Photo", userId);
        }
        return new UserPhoto(bytes, user.getPhotoContentType());
    }

    private static final long MAX_PHOTO_BYTES = 2L * 1024 * 1024;

    private static String detectImageType(byte[] b) {
        if (b.length >= 3 && (b[0] & 0xFF) == 0xFF && (b[1] & 0xFF) == 0xD8 && (b[2] & 0xFF) == 0xFF) return "image/jpeg";
        if (b.length >= 4 && (b[0] & 0xFF) == 0x89 && b[1] == 'P' && b[2] == 'N' && b[3] == 'G') return "image/png";
        if (b.length >= 12 && b[0] == 'R' && b[1] == 'I' && b[2] == 'F' && b[3] == 'F'
                && b[8] == 'W' && b[9] == 'E' && b[10] == 'B' && b[11] == 'P') return "image/webp";
        return null;
    }

    @Override
    @Transactional
    public void suspend(UUID userId, UUID actingAdminId, String reason) {
        User user = getEntityById(userId);
        user.setStatus(UserStatus.SUSPENDED);
        userRepository.save(user);
        // Bloque immédiatement toute nouvelle authentification côté Keycloak — sans ce Sync,
        // un utilisateur suspendu localement pourrait quand même obtenir un token valide,
        // puisque l'authentification ne passe plus par ce backend (voir KeycloakAdminClient).
        keycloakAdminClient.setEnabled(user.getKeycloakId(), false);
        audit(actingAdminId, userId, "USER_SUSPENDED", reason);
    }

    @Override
    @Transactional
    public void deactivateMe(UUID userId) {
        User user = getEntityById(userId);
        boolean admin = user.getRoles().stream().anyMatch(r -> r.getName() == RoleType.ADMIN);
        if (admin) {
            throw new BadRequestException(
                    "Un compte administrateur ne peut pas être désactivé ici : demandez à un autre administrateur.");
        }
        Set<BookingStatus> openBookings = Set.of(BookingStatus.PENDING, BookingStatus.CONFIRMED);
        Set<TripStatus> openTrips = Set.of(TripStatus.PUBLISHED, TripStatus.FULL, TripStatus.IN_PROGRESS);
        if (bookingRepository.existsByPassengerIdAndStatusIn(userId, openBookings)
                || bookingRepository.existsByTripDriverUserIdAndStatusIn(userId, openBookings)
                || tripRepository.existsByDriverUserIdAndStatusIn(userId, openTrips)) {
            throw new BadRequestException(
                    "Vous avez encore des réservations ou des trajets en cours : annulez-les ou terminez-les avant de désactiver votre compte.");
        }
        user.setStatus(UserStatus.INACTIVE);
        userRepository.save(user);
        // Empêche toute nouvelle connexion (le service client peut réactiver le compte).
        keycloakAdminClient.setEnabled(user.getKeycloakId(), false);
        audit(userId, userId, "USER_SELF_DEACTIVATED", null);
    }

    @Override
    @Transactional
    public void deleteMe(UUID userId) {
        User user = getEntityById(userId);
        if (user.getAnonymizedAt() != null) {
            return; // déjà supprimé : la demande répétée est sans effet
        }
        boolean admin = user.getRoles().stream().anyMatch(r -> r.getName() == RoleType.ADMIN);
        if (admin) {
            throw new BadRequestException(
                    "Un compte administrateur ne peut pas être supprimé ici : demandez à un autre administrateur.");
        }
        Set<BookingStatus> openBookings = Set.of(BookingStatus.PENDING, BookingStatus.CONFIRMED);
        Set<TripStatus> openTrips = Set.of(TripStatus.PUBLISHED, TripStatus.FULL, TripStatus.IN_PROGRESS);
        if (bookingRepository.existsByPassengerIdAndStatusIn(userId, openBookings)
                || bookingRepository.existsByTripDriverUserIdAndStatusIn(userId, openBookings)
                || tripRepository.existsByDriverUserIdAndStatusIn(userId, openTrips)) {
            throw new BadRequestException(
                    "Vous avez encore des réservations ou des trajets en cours : annulez-les ou terminez-les avant de supprimer votre compte.");
        }
        if (bookingRepository.existsByPassengerIdAndRefundAmountGreaterThanAndRefundedAtIsNull(
                userId, java.math.BigDecimal.ZERO)) {
            throw new BadRequestException(
                    "Un remboursement vous est encore dû : attendez qu'il soit versé avant de supprimer votre compte, ou contactez le service client.");
        }

        String keycloakId = user.getKeycloakId();
        String suffix = userId.toString();
        // clearPhoto vide le contexte de persistance : on efface la photo d'abord, puis on recharge le compte.
        userRepository.clearPhoto(userId);
        user = getEntityById(userId);
        user.setFirstName("Compte");
        user.setLastName("supprimé");
        user.setEmail("supprime-" + suffix + "@anonyme.invalid");
        user.setPhone(null);
        user.setPhoneVerified(false);
        user.setEmailVerified(false);
        user.setDateOfBirth(null);
        user.setProfilePicture(null);
        user.setRegion(null);
        user.setLastLoginAt(null);
        user.setStatus(UserStatus.INACTIVE);
        user.setEnabled(false);
        user.setAnonymizedAt(Instant.now());
        userRepository.save(user);

        if (user.getPassengerProfile() != null) {
            user.getPassengerProfile().setBio(null);
            user.getPassengerProfile().setPreferences(null);
        }
        if (user.getDriverProfile() != null) {
            // Documents (pièce d'identité, permis, carte grise, assurance) : effacés ; numéros remplacés.
            user.getDriverProfile().getVerifications().clear();
            user.getDriverProfile().setLicenseNumber("SUPPRIME-" + suffix);
            user.getDriverProfile().getVehicles().forEach(vehicle ->
                    vehicle.setRegistrationNumber("SUPPR-" + vehicle.getId().toString().substring(0, 8)));
        }

        userDeviceRepository.deleteByUserId(userId);
        notificationRepository.deleteByRecipientId(userId);
        phoneVerificationRepository.deleteByUserId(userId);
        supportMessageRepository.clearPhoneNumbers(userId);
        audit(userId, userId, "USER_SELF_DELETED", null);

        // En dernier : si Keycloak refuse, la transaction est annulée et rien n'est effacé côté base.
        keycloakAdminClient.deleteUser(keycloakId);
    }

    @Override
    @Transactional
    public void activate(UUID userId, UUID actingAdminId) {
        User user = getEntityById(userId);
        user.setStatus(UserStatus.ACTIVE);
        userRepository.save(user);
        keycloakAdminClient.setEnabled(user.getKeycloakId(), true);
        audit(actingAdminId, userId, "USER_ACTIVATED", null);
    }

    @Override
    @Transactional
    public UserResponse updateRoles(UUID userId, UUID actingAdminId, Set<RoleType> roles) {
        if (roles == null || roles.isEmpty()) {
            throw new BadRequestException("Au moins un rôle est requis");
        }
        if (userId.equals(actingAdminId) && !roles.contains(RoleType.ADMIN)) {
            // Évite qu'un administrateur se retire lui-même l'accès à l'administration.
            throw new BadRequestException("Vous ne pouvez pas retirer votre propre rôle ADMIN");
        }
        User user = getEntityById(userId);
        Set<String> previous = user.getRoles().stream().map(r -> r.getName().name()).collect(Collectors.toCollection(java.util.TreeSet::new));
        Set<String> desired = roles.stream().map(Enum::name).collect(Collectors.toCollection(java.util.TreeSet::new));

        // Keycloak d'abord : si l'appel échoue, la transaction locale est annulée (rien n'est modifié).
        Set<String> managed = Arrays.stream(RoleType.values()).map(Enum::name).collect(Collectors.toSet());
        keycloakAdminClient.syncRealmRoles(user.getKeycloakId(), desired, managed);

        Set<Role> resolved = new HashSet<>();
        for (RoleType type : roles) {
            resolved.add(roleRepository.findByName(type)
                    .orElseThrow(() -> new BadRequestException("Rôle inconnu : " + type)));
        }
        user.setRoles(resolved);
        userRepository.save(user);
        audit(actingAdminId, userId, "USER_ROLES_UPDATED", previous + " -> " + desired);
        return userMapper.toResponse(user);
    }

    private void audit(UUID actorId, UUID targetUserId, String action, String details) {
        AuditLog log = AuditLog.builder()
                .actor(actorId != null ? getEntityById(actorId) : null)
                .entityType("User")
                .entityId(targetUserId)
                .action(action)
                .details(details)
                .build();
        auditLogRepository.save(log);
    }
}
