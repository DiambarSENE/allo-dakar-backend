package sn.diafoune.allo_dakar.services.phone;

import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.diafoune.allo_dakar.commons.configs.PhoneVerificationProperties;
import sn.diafoune.allo_dakar.commons.configs.SmsProperties;
import sn.diafoune.allo_dakar.entities.PhoneVerification;
import sn.diafoune.allo_dakar.entities.User;
import sn.diafoune.allo_dakar.exceptions.BadRequestException;
import sn.diafoune.allo_dakar.exceptions.ResourceNotFoundException;
import sn.diafoune.allo_dakar.repositories.PhoneVerificationRepository;
import sn.diafoune.allo_dakar.repositories.UserRepository;
import sn.diafoune.allo_dakar.services.sms.SmsNotificationService;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Preuve de possession d'un numéro de téléphone par code SMS à 6 chiffres (OTP).
 * Le code est haché avec un sel propre à chaque envoi, expire vite, est limité en essais et en envois.
 */
@Service
@RequiredArgsConstructor
public class PhoneVerificationService {

    private static final Logger log = LoggerFactory.getLogger(PhoneVerificationService.class);
    private static final SecureRandom RANDOM = new SecureRandom();

    private final PhoneVerificationRepository repository;
    private final UserRepository userRepository;
    private final SmsNotificationService smsNotificationService;
    private final PhoneVerificationProperties properties;
    private final SmsProperties smsProperties;

    /** Vrai si un numéro vérifié est exigé (option activée ET SMS opérationnels). */
    public boolean isEnforced() {
        return properties.required() && smsProperties.enabled();
    }

    /** Refuse l'action si l'exigence est active et que le numéro de l'utilisateur n'est pas vérifié. */
    @Transactional(readOnly = true)
    public void requireVerified(UUID userId) {
        if (!isEnforced()) {
            return;
        }
        User user = getUser(userId);
        if (user.getPhone() == null || user.getPhone().isBlank()) {
            throw new BadRequestException("Ajoutez votre numéro de téléphone dans « Mon profil » pour continuer");
        }
        if (!user.isPhoneVerified()) {
            throw new BadRequestException("Vérifiez votre numéro de téléphone (code SMS) dans « Mon profil » pour continuer");
        }
    }

    /** Envoie un nouveau code au numéro enregistré dans le profil. */
    @Transactional
    public void requestCode(UUID userId) {
        User user = getUser(userId);
        if (user.getPhone() == null || user.getPhone().isBlank()) {
            throw new BadRequestException("Enregistrez d'abord votre numéro de téléphone");
        }
        if (user.isPhoneVerified()) {
            throw new BadRequestException("Votre numéro est déjà vérifié");
        }
        Instant now = Instant.now();
        repository.findFirstByUserIdOrderByCreatedAtDesc(userId).ifPresent(last -> {
            if (last.getCreatedAt() != null
                    && last.getCreatedAt().isAfter(now.minusSeconds(properties.resendCooldownSeconds()))) {
                throw new BadRequestException("Patientez quelques secondes avant de demander un nouveau code");
            }
        });
        if (repository.countByUserIdAndCreatedAtAfter(userId, now.minus(Duration.ofHours(1))) >= properties.maxSendsPerHour()) {
            throw new BadRequestException("Trop de codes demandés. Réessayez dans une heure.");
        }

        String code = String.format("%06d", RANDOM.nextInt(1_000_000));
        String salt = HexFormat.of().formatHex(randomBytes(16));
        repository.deleteByUserId(userId);
        repository.save(PhoneVerification.builder()
                .user(user).phone(user.getPhone()).salt(salt)
                .codeHash(hash(salt, userId, user.getPhone(), code))
                .expiresAt(now.plus(Duration.ofMinutes(properties.codeTtlMinutes()))).build());

        // Envoi synchrone : si le SMS échoue, l'exception annule l'enregistrement du code.
        smsNotificationService.sendNow(user.getPhone(),
                "Allo Dakar : votre code de vérification est " + code + ". Il expire dans "
                        + properties.codeTtlMinutes() + " min. Ne le communiquez à personne.");
        log.info("PHONE_OTP_SENT userId={}", userId);
    }

    /** Vérifie le code ; les mauvais essais restent comptés même si l'exception annule le reste. */
    @Transactional(noRollbackFor = BadRequestException.class)
    public void verify(UUID userId, String code) {
        User user = getUser(userId);
        PhoneVerification pending = repository.findFirstByUserIdOrderByCreatedAtDesc(userId)
                .filter(p -> p.getPhone().equals(user.getPhone()))
                .orElseThrow(() -> new BadRequestException("Aucun code en attente : demandez-en un nouveau"));

        if (pending.getExpiresAt().isBefore(Instant.now())) {
            repository.delete(pending);
            throw new BadRequestException("Ce code a expiré : demandez-en un nouveau");
        }
        if (pending.getAttempts() >= properties.maxAttempts()) {
            repository.delete(pending);
            throw new BadRequestException("Trop d'essais : demandez un nouveau code");
        }

        String expected = pending.getCodeHash();
        String received = hash(pending.getSalt(), userId, pending.getPhone(), code == null ? "" : code.trim());
        if (!MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8), received.getBytes(StandardCharsets.UTF_8))) {
            pending.setAttempts(pending.getAttempts() + 1);
            repository.save(pending);
            int left = Math.max(0, properties.maxAttempts() - pending.getAttempts());
            throw new BadRequestException("Code incorrect. Il vous reste " + left + " essai(s).");
        }

        user.setPhoneVerified(true);
        userRepository.save(user);
        repository.deleteByUserId(userId);
        log.info("PHONE_VERIFIED userId={}", userId);
    }

    static String hash(String salt, UUID userId, String phone, String code) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(
                    digest.digest((salt + ":" + userId + ":" + phone + ":" + code).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException(ex);
        }
    }

    private static byte[] randomBytes(int n) {
        byte[] bytes = new byte[n];
        RANDOM.nextBytes(bytes);
        return bytes;
    }

    private User getUser(UUID userId) {
        return userRepository.findById(userId).orElseThrow(() -> ResourceNotFoundException.of("User", userId));
    }
}
