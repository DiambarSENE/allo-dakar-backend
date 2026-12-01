package sn.diafoune.allo_dakar.repositories;

import org.springframework.data.domain.Page;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import sn.diafoune.allo_dakar.entities.DriverVerification;
import sn.diafoune.allo_dakar.entities.enums.VerificationWorkflowStatus;

import java.util.List;
import java.util.UUID;

public interface DriverVerificationRepository extends JpaRepository<DriverVerification, UUID> {

    List<DriverVerification> findByDriverId(UUID driverId);

    /** Nombre de CONDUCTEURS (et non de pièces) ayant au moins une pièce dans l'un de ces statuts. */
    @Query("select count(distinct v.driver.id) from DriverVerification v where v.status in :statuses")
    long countDriversByStatusIn(@Param("statuses") java.util.Collection<VerificationWorkflowStatus> statuses);

    Page<DriverVerification> findByStatusIn(List<VerificationWorkflowStatus> statuses, Pageable pageable);
}
