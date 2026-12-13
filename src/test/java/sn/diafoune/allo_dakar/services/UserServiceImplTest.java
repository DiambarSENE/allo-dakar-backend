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
}
