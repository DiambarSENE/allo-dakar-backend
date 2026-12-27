package sn.diafoune.allo_dakar.services;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import sn.diafoune.allo_dakar.entities.Role;
import sn.diafoune.allo_dakar.entities.User;
import sn.diafoune.allo_dakar.entities.enums.RoleType;
import sn.diafoune.allo_dakar.entities.enums.UserStatus;
import sn.diafoune.allo_dakar.exceptions.BadRequestException;
import sn.diafoune.allo_dakar.repositories.AuditLogRepository;
import sn.diafoune.allo_dakar.repositories.BookingRepository;
import sn.diafoune.allo_dakar.repositories.TripRepository;
import sn.diafoune.allo_dakar.repositories.UserDeviceRepository;
import sn.diafoune.allo_dakar.repositories.NotificationRepository;
import sn.diafoune.allo_dakar.repositories.PhoneVerificationRepository;
import sn.diafoune.allo_dakar.repositories.SupportMessageRepository;
import sn.diafoune.allo_dakar.entities.DriverProfile;
import sn.diafoune.allo_dakar.entities.DriverVerification;
import sn.diafoune.allo_dakar.entities.Vehicle;
import sn.diafoune.allo_dakar.security.keycloak.KeycloakIntegrationException;
import sn.diafoune.allo_dakar.repositories.UserRepository;
import sn.diafoune.allo_dakar.security.keycloak.KeycloakAdminClient;
import sn.diafoune.allo_dakar.services.impl.UserServiceImpl;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Désactivation de son propre compte : refusée s'il reste des réservations/trajets en cours ou pour un admin. */
@ExtendWith(MockitoExtension.class)
class UserServiceImplTest {

    @Mock private UserRepository userRepository;
    @Mock private BookingRepository bookingRepository;
    @Mock private TripRepository tripRepository;
    @Mock private AuditLogRepository auditLogRepository;
    @Mock private UserDeviceRepository userDeviceRepository;
    @Mock private NotificationRepository notificationRepository;
    @Mock private PhoneVerificationRepository phoneVerificationRepository;
    @Mock private SupportMessageRepository supportMessageRepository;
    @Mock private KeycloakAdminClient keycloakAdminClient;

    @InjectMocks private UserServiceImpl service;

    private final UUID userId = UUID.randomUUID();
    private User user;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setKeycloakId("kc-123");
        user.setStatus(UserStatus.ACTIVE);
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
    }

    @Test
    void desactiveLeCompteQuandRienNEstEnCours() {
        service.deactivateMe(userId);

        assertThat(user.getStatus()).isEqualTo(UserStatus.INACTIVE);
        verify(userRepository).save(user);
        verify(keycloakAdminClient).setEnabled("kc-123", false);
    }

    @Test
    void refuseQuandUneReservationDePassagerEstEnCours() {
        when(bookingRepository.existsByPassengerIdAndStatusIn(any(), any())).thenReturn(true);

        assertThatThrownBy(() -> service.deactivateMe(userId)).isInstanceOf(BadRequestException.class);

        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        verify(keycloakAdminClient, never()).setEnabled(anyString(), anyBoolean());
    }

    @Test
    void refuseQuandUnTrajetDeConducteurEstEnCours() {
        when(tripRepository.existsByDriverUserIdAndStatusIn(any(), any())).thenReturn(true);

        assertThatThrownBy(() -> service.deactivateMe(userId)).isInstanceOf(BadRequestException.class);

        verify(keycloakAdminClient, never()).setEnabled(anyString(), anyBoolean());
    }

    @Test
    void refuseUnAdministrateur() {
        Role admin = new Role();
        admin.setName(RoleType.ADMIN);
        user.getRoles().add(admin);

        assertThatThrownBy(() -> service.deactivateMe(userId)).isInstanceOf(BadRequestException.class);

        assertThat(user.getStatus()).isEqualTo(UserStatus.ACTIVE);
        verify(keycloakAdminClient, never()).setEnabled(anyString(), anyBoolean());
    }

    @Test
    void supprimeLeCompteEtAnonymiseLesDonneesPersonnelles() {
        user.setFirstName("Awa");
        user.setLastName("Diop");
        user.setEmail("awa@example.com");
        user.setPhone("+221771234567");
        user.setPhoneVerified(true);
        user.setDateOfBirth(java.time.LocalDate.of(1995, 3, 2));
        user.setRegion("Dakar");
        DriverProfile profile = DriverProfile.builder().licenseNumber("PERMIS-123").build();
        profile.getVerifications().add(new DriverVerification());
        Vehicle vehicle = new Vehicle();
        vehicle.setId(UUID.randomUUID());
        vehicle.setRegistrationNumber("DK-123-AB");
        profile.getVehicles().add(vehicle);
        user.setDriverProfile(profile);

        service.deleteMe(userId);

        assertThat(user.getFirstName()).isEqualTo("Compte");
        assertThat(user.getEmail()).doesNotContain("awa").endsWith("@anonyme.invalid");
        assertThat(user.getPhone()).isNull();
        assertThat(user.isPhoneVerified()).isFalse();
        assertThat(user.getDateOfBirth()).isNull();
        assertThat(user.getRegion()).isNull();
        assertThat(user.getStatus()).isEqualTo(UserStatus.INACTIVE);
        assertThat(user.isEnabled()).isFalse();
        assertThat(user.getAnonymizedAt()).isNotNull();
        assertThat(profile.getVerifications()).isEmpty();
        assertThat(profile.getLicenseNumber()).startsWith("SUPPRIME-");
        assertThat(vehicle.getRegistrationNumber()).startsWith("SUPPR-");
        verify(userRepository).clearPhoto(userId);
        verify(userDeviceRepository).deleteByUserId(userId);
        verify(notificationRepository).deleteByRecipientId(userId);
        verify(phoneVerificationRepository).deleteByUserId(userId);
        verify(supportMessageRepository).clearPhoneNumbers(userId);
        verify(keycloakAdminClient).deleteUser("kc-123");
    }

    @Test
    void suppressionRefuseeQuandUnRemboursementEstEncoreDu() {
        when(bookingRepository.existsByPassengerIdAndRefundAmountGreaterThanAndRefundedAtIsNull(any(), any()))
                .thenReturn(true);

        assertThatThrownBy(() -> service.deleteMe(userId)).isInstanceOf(BadRequestException.class);

        assertThat(user.getAnonymizedAt()).isNull();
        verify(keycloakAdminClient, never()).deleteUser(anyString());
    }

    @Test
    void suppressionRefuseeQuandUneReservationEstEnCours() {
        when(bookingRepository.existsByPassengerIdAndStatusIn(any(), any())).thenReturn(true);

        assertThatThrownBy(() -> service.deleteMe(userId)).isInstanceOf(BadRequestException.class);

        assertThat(user.getAnonymizedAt()).isNull();
        verify(keycloakAdminClient, never()).deleteUser(anyString());
    }

    @Test
    void suppressionRefuseePourUnAdministrateur() {
        Role admin = new Role();
        admin.setName(RoleType.ADMIN);
        user.getRoles().add(admin);

        assertThatThrownBy(() -> service.deleteMe(userId)).isInstanceOf(BadRequestException.class);

        verify(keycloakAdminClient, never()).deleteUser(anyString());
    }

    @Test
    void suppressionRepeteeNeFaitRien() {
        user.setAnonymizedAt(java.time.Instant.now());

        service.deleteMe(userId);

        verify(keycloakAdminClient, never()).deleteUser(anyString());
        verify(userDeviceRepository, never()).deleteByUserId(any());
    }

    @Test
    void suppressionPropageLEchecKeycloakPourAnnulerLaTransaction() {
        doThrow(new KeycloakIntegrationException("indisponible")).when(keycloakAdminClient).deleteUser("kc-123");

        assertThatThrownBy(() -> service.deleteMe(userId)).isInstanceOf(KeycloakIntegrationException.class);
    }
}
