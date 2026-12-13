package sn.diafoune.allo_dakar.services.interfaces;

import sn.diafoune.allo_dakar.web.dtos.user.DeviceResponse;
import sn.diafoune.allo_dakar.web.dtos.user.RegisterDeviceRequest;

import java.util.List;
import java.util.UUID;

public interface UserDeviceService {

    /** Enregistre l'appareil de l'utilisateur, ou met à jour sa dernière activité s'il est déjà connu. */
    DeviceResponse register(UUID userId, RegisterDeviceRequest request, String ip);

    /** Appareils d'un utilisateur, le plus récent d'abord (réservé à l'administration). */
    List<DeviceResponse> listForUser(UUID userId);

    /** Comptes vus sur une même installation de l'application (réservé à l'administration). */
    List<DeviceResponse> listByInstallId(String installId);
}
