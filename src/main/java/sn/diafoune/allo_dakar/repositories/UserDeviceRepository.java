package sn.diafoune.allo_dakar.repositories;

import org.springframework.data.jpa.repository.JpaRepository;
import sn.diafoune.allo_dakar.entities.UserDevice;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UserDeviceRepository extends JpaRepository<UserDevice, UUID> {

    Optional<UserDevice> findByUserIdAndInstallId(UUID userId, String installId);

    List<UserDevice> findByUserIdOrderByLastSeenAtDesc(UUID userId);

    /** Tous les comptes vus sur une même installation de l'application. */
    List<UserDevice> findByInstallIdOrderByLastSeenAtDesc(String installId);

    void deleteByUserId(UUID userId);
}
