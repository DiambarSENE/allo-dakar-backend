package sn.diafoune.allo_dakar.web.controllers;

import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import sn.diafoune.allo_dakar.commons.utils.PaginationUtils;
import sn.diafoune.allo_dakar.entities.User;
import sn.diafoune.allo_dakar.entities.Vehicle;
import sn.diafoune.allo_dakar.entities.enums.VehicleStatus;
import sn.diafoune.allo_dakar.exceptions.ResourceNotFoundException;
import sn.diafoune.allo_dakar.repositories.VehicleRepository;
import sn.diafoune.allo_dakar.web.dtos.common.ApiResponse;
import sn.diafoune.allo_dakar.web.dtos.common.PagedResponse;
import sn.diafoune.allo_dakar.web.dtos.vehicle.AdminVehicleResponse;

import java.util.UUID;

/** Administration : tous les véhicules enregistrés (actifs, désactivés ou en maintenance). ADMIN uniquement (/api/v1/admin/**). */
@RestController
@RequestMapping("/api/v1/admin/vehicles")
@RequiredArgsConstructor
public class AdminVehicleController {

    private final VehicleRepository vehicleRepository;

    @GetMapping
    @Transactional(readOnly = true)
    public PagedResponse<AdminVehicleResponse> list(@RequestParam(required = false) Integer page,
                                                      @RequestParam(required = false) Integer size) {
        return PagedResponse.of("Véhicules récupérés",
                vehicleRepository.findAll(PaginationUtils.of(page, size, "createdAt", "desc")).map(this::toResponse));
    }

    /** Active, désactive ou met en maintenance un véhicule (sans jamais le supprimer). */
    @PostMapping("/{id}/status")
    @Transactional
    public ApiResponse<AdminVehicleResponse> setStatus(@PathVariable UUID id, @RequestParam VehicleStatus status) {
        Vehicle vehicle = vehicleRepository.findById(id).orElseThrow(() -> ResourceNotFoundException.of("Vehicle", id));
        vehicle.setStatus(status);
        return ApiResponse.of("Statut du véhicule mis à jour", toResponse(vehicleRepository.save(vehicle)));
    }

    private AdminVehicleResponse toResponse(Vehicle v) {
        User owner = v.getDriver().getUser();
        return new AdminVehicleResponse(v.getId(), v.getBrand(), v.getModel(), v.getRegistrationNumber(), v.getColor(),
                v.getYear(), v.getNumberOfSeats(), v.getVehicleType(), v.getStatus(), owner.getId(),
                (owner.getFirstName() + " " + owner.getLastName()).trim(), owner.getEmail(), owner.getPhone(), v.getCreatedAt());
    }
}
