package sn.diafoune.allo_dakar.services.impl;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.diafoune.allo_dakar.entities.User;
import sn.diafoune.allo_dakar.entities.UserDevice;
import sn.diafoune.allo_dakar.exceptions.ResourceNotFoundException;
import sn.diafoune.allo_dakar.repositories.UserDeviceRepository;
import sn.diafoune.allo_dakar.repositories.UserRepository;
import sn.diafoune.allo_dakar.services.interfaces.UserDeviceService;
import sn.diafoune.allo_dakar.web.dtos.user.DeviceResponse;
import sn.diafoune.allo_dakar.web.dtos.user.RegisterDeviceRequest;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class UserDeviceServiceImpl implements UserDeviceService {

    private final UserDeviceRepository userDeviceRepository;
    private final UserRepository userRepository;

    @Override
    @Transactional
    public DeviceResponse register(UUID userId, RegisterDeviceRequest request, String ip) {
        Instant now = Instant.now();
        UserDevice device = userDeviceRepository.findByUserIdAndInstallId(userId, request.installId())
                .orElseGet(() -> {
                    User user = userRepository.findById(userId)
                            .orElseThrow(() -> ResourceNotFoundException.of("User", userId));
                    return UserDevice.builder()
                            .user(user)
                            .installId(request.installId())
                            .firstSeenAt(now)
                            .build();
                });
        device.setPlatform(request.platform());
        device.setBrand(blankToNull(request.brand()));
        device.setModel(blankToNull(request.model()));
        device.setOsVersion(blankToNull(request.osVersion()));
        device.setAppVersion(blankToNull(request.appVersion()));
        device.setLocale(blankToNull(request.locale()));
        device.setLastIp(blankToNull(ip));
        device.setLastSeenAt(now);
        return toResponse(userDeviceRepository.save(device));
    }

    @Override
    @Transactional(readOnly = true)
    public List<DeviceResponse> listForUser(UUID userId) {
        return userDeviceRepository.findByUserIdOrderByLastSeenAtDesc(userId).stream().map(this::toResponse).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<DeviceResponse> listByInstallId(String installId) {
        return userDeviceRepository.findByInstallIdOrderByLastSeenAtDesc(installId).stream().map(this::toResponse).toList();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private DeviceResponse toResponse(UserDevice d) {
        return new DeviceResponse(d.getId(), d.getUser().getId(), d.getInstallId(), d.getPlatform(), d.getBrand(),
                d.getModel(), d.getOsVersion(), d.getAppVersion(), d.getLocale(), d.getLastIp(),
                d.getFirstSeenAt(), d.getLastSeenAt());
    }
}
