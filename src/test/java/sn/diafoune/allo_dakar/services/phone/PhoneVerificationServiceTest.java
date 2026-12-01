package sn.diafoune.allo_dakar.services.phone;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import sn.diafoune.allo_dakar.commons.configs.PhoneVerificationProperties;
import sn.diafoune.allo_dakar.commons.configs.SmsProperties;
import sn.diafoune.allo_dakar.entities.PhoneVerification;
import sn.diafoune.allo_dakar.entities.User;
import sn.diafoune.allo_dakar.exceptions.BadRequestException;
import sn.diafoune.allo_dakar.repositories.PhoneVerificationRepository;
import sn.diafoune.allo_dakar.repositories.UserRepository;
import sn.diafoune.allo_dakar.services.sms.SmsNotificationService;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PhoneVerificationServiceTest {

    private static final String PHONE = "+221771234567";

    @Mock private PhoneVerificationRepository repository;
    @Mock private UserRepository userRepository;
    @Mock private SmsNotificationService smsNotificationService;

    private PhoneVerificationService service;
    private final UUID userId = UUID.randomUUID();
    private User user;

    @BeforeEach
    void setUp() {
        PhoneVerificationProperties properties = new PhoneVerificationProperties(true, 10, 3, 60, 5);
        SmsProperties sms = new SmsProperties(true, "log", "221",
                new SmsProperties.Twilio(null, null, null), new SmsProperties.Orange(null, null));
        service = new PhoneVerificationService(repository, userRepository, smsNotificationService, properties, sms);
        user = User.builder().phone(PHONE).build();
        user.setId(userId);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
    }

    private PhoneVerification pending(String code, Instant expiresAt, int attempts) {
        String salt = "abcdef0123456789";
        return PhoneVerification.builder().user(user).phone(PHONE).salt(salt)
                .codeHash(PhoneVerificationService.hash(salt, userId, PHONE, code))
                .expiresAt(expiresAt).attempts(attempts).build();
    }

    @Test
    void correctCodeMarksThePhoneAsVerified() {
        when(repository.findFirstByUserIdOrderByCreatedAtDesc(userId))
                .thenReturn(Optional.of(pending("123456", Instant.now().plusSeconds(300), 0)));

        service.verify(userId, "123456");

        assertThat(user.isPhoneVerified()).isTrue();
        verify(repository).deleteByUserId(userId);
    }

    @Test
    void wrongCodeIsRejectedAndCounted() {
        PhoneVerification p = pending("123456", Instant.now().plusSeconds(300), 0);
        when(repository.findFirstByUserIdOrderByCreatedAtDesc(userId)).thenReturn(Optional.of(p));

        assertThatThrownBy(() -> service.verify(userId, "000000")).isInstanceOf(BadRequestException.class);

        assertThat(p.getAttempts()).isEqualTo(1);
        assertThat(user.isPhoneVerified()).isFalse();
        verify(repository).save(p);
    }

    @Test
    void expiredCodeIsRejected() {
        when(repository.findFirstByUserIdOrderByCreatedAtDesc(userId))
                .thenReturn(Optional.of(pending("123456", Instant.now().minusSeconds(5), 0)));

        assertThatThrownBy(() -> service.verify(userId, "123456")).isInstanceOf(BadRequestException.class);
        assertThat(user.isPhoneVerified()).isFalse();
    }

    @Test
    void tooManyAttemptsBlocksEvenTheRightCode() {
        when(repository.findFirstByUserIdOrderByCreatedAtDesc(userId))
                .thenReturn(Optional.of(pending("123456", Instant.now().plusSeconds(300), 3)));

        assertThatThrownBy(() -> service.verify(userId, "123456")).isInstanceOf(BadRequestException.class);
        assertThat(user.isPhoneVerified()).isFalse();
    }

    @Test
    void requireVerifiedBlocksAnUnverifiedPhoneWhenEnforced() {
        assertThatThrownBy(() -> service.requireVerified(userId)).isInstanceOf(BadRequestException.class);
        user.setPhoneVerified(true);
        service.requireVerified(userId); // ne lève plus d'exception
    }

    @Test
    void requestCodeSendsAnSmsToTheProfileNumber() {
        when(repository.findFirstByUserIdOrderByCreatedAtDesc(userId)).thenReturn(Optional.empty());

        service.requestCode(userId);

        verify(repository).save(any(PhoneVerification.class));
        verify(smsNotificationService).sendNow(org.mockito.ArgumentMatchers.eq(PHONE), org.mockito.ArgumentMatchers.contains("code de vérification"));
    }
}
