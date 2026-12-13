package sn.diafoune.allo_dakar.services;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import sn.diafoune.allo_dakar.entities.User;
import sn.diafoune.allo_dakar.entities.UserDevice;
import sn.diafoune.allo_dakar.entities.enums.DevicePlatform;
import sn.diafoune.allo_dakar.repositories.UserDeviceRepository;
import sn.diafoune.allo_dakar.repositories.UserRepository;
import sn.diafoune.allo_dakar.services.impl.UserDeviceServiceImpl;
import sn.diafoune.allo_dakar.web.dtos.user.DeviceResponse;
import sn.diafoune.allo_dakar.web.dtos.user.RegisterDeviceRequest;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Enregistrement des appareils : création au premier passage, simple mise à jour ensuite. */
@ExtendWith(MockitoExtension.class)
class UserDeviceServiceImplTest {

    @Mock private UserDeviceRepository userDeviceRepository;
    @Mock private UserRepository userRepository;

    @InjectMocks private UserDeviceServiceImpl service;

    private final UUID userId = UUID.randomUUID();
    private User user;

    @BeforeEach
    void setUp() {
        user = new User();
        user.setId(userId);
    }

    private RegisterDeviceRequest request(String brand, String model) {
        return new RegisterDeviceRequest("install-1234", DevicePlatform.ANDROID, brand, model, "Android 14", "1.0.0", "fr_FR");
    }

    @Test
    void creeUnAppareilInconnuEtEnregistreSaPremiereVisite() {
        when(userDeviceRepository.findByUserIdAndInstallId(userId, "install-1234")).thenReturn(Optional.empty());
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(userDeviceRepository.save(any(UserDevice.class))).thenAnswer(inv -> inv.getArgument(0));

        DeviceResponse response = service.register(userId, request("samsung", "SM-A546B"), "41.82.0.10");

        ArgumentCaptor<UserDevice> saved = ArgumentCaptor.forClass(UserDevice.class);
        verify(userDeviceRepository).save(saved.capture());
        UserDevice device = saved.getValue();
        assertThat(device.getUser()).isSameAs(user);
        assertThat(device.getInstallId()).isEqualTo("install-1234");
        assertThat(device.getFirstSeenAt()).isNotNull().isEqualTo(device.getLastSeenAt());
        assertThat(device.getLastIp()).isEqualTo("41.82.0.10");
        assertThat(response.model()).isEqualTo("SM-A546B");
        assertThat(response.userId()).isEqualTo(userId);
    }

    @Test
    void metSeulementAJourUnAppareilDejaConnu() {
        Instant firstSeen = Instant.parse("2026-01-01T10:00:00Z");
        UserDevice existing = UserDevice.builder()
                .user(user).installId("install-1234").platform(DevicePlatform.ANDROID)
                .model("ancien modèle").firstSeenAt(firstSeen).lastSeenAt(firstSeen).build();
        when(userDeviceRepository.findByUserIdAndInstallId(userId, "install-1234")).thenReturn(Optional.of(existing));
        when(userDeviceRepository.save(existing)).thenReturn(existing);

        service.register(userId, request("samsung", "SM-A546B"), "41.82.0.11");

        assertThat(existing.getFirstSeenAt()).isEqualTo(firstSeen);
        assertThat(existing.getLastSeenAt()).isAfter(firstSeen);
        assertThat(existing.getModel()).isEqualTo("SM-A546B");
        assertThat(existing.getLastIp()).isEqualTo("41.82.0.11");
        verifyNoInteractions(userRepository);
    }

    @Test
    void lesChampsVidesSontEnregistresCommeAbsents() {
        when(userDeviceRepository.findByUserIdAndInstallId(userId, "install-1234")).thenReturn(Optional.empty());
        when(userRepository.findById(userId)).thenReturn(Optional.of(user));
        when(userDeviceRepository.save(any(UserDevice.class))).thenAnswer(inv -> inv.getArgument(0));

        DeviceResponse response = service.register(userId, request("  ", ""), null);

        assertThat(response.brand()).isNull();
        assertThat(response.model()).isNull();
        assertThat(response.lastIp()).isNull();
    }

    @Test
    void listeLesComptesVusSurUneMemeInstallation() {
        UserDevice a = UserDevice.builder().user(user).installId("install-1234").platform(DevicePlatform.ANDROID)
                .firstSeenAt(Instant.now()).lastSeenAt(Instant.now()).build();
        when(userDeviceRepository.findByInstallIdOrderByLastSeenAtDesc("install-1234")).thenReturn(List.of(a));

        assertThat(service.listByInstallId("install-1234")).hasSize(1)
                .first().extracting(DeviceResponse::userId).isEqualTo(userId);
    }
}
