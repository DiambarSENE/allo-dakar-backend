package sn.diafoune.allo_dakar.services.interfaces;

import sn.diafoune.allo_dakar.entities.User;
import sn.diafoune.allo_dakar.web.dtos.user.UpdateUserRequest;
import sn.diafoune.allo_dakar.web.dtos.user.UserResponse;

import java.util.UUID;

public interface UserService {

    User getEntityById(UUID id);

    UserResponse getById(UUID id);

    UserResponse updateMe(UUID userId, UpdateUserRequest request);

    /** §43 "Rechercher un utilisateur" (service client/admin) — recherche vide = liste complète paginée. */
    org.springframework.data.domain.Page<UserResponse> search(String search, org.springframework.data.domain.Pageable pageable);

    void suspend(UUID userId, UUID actingAdminId, String reason);

    /**
     * Désactivation de son propre compte (réversible par le service client via activate()).
     * Refusée tant qu'il reste des réservations ou trajets en cours, et pour un administrateur.
     */
    void deactivateMe(UUID userId);

    /**
     * Supprime mon compte : les données personnelles sont effacées ou anonymisées, le compte Keycloak est
     * supprimé. Irréversible. Les réservations et paiements restent, sans nom lisible, pour la comptabilité.
     */
    void deleteMe(UUID userId);

    void activate(UUID userId, UUID actingAdminId);

    UserResponse uploadPhoto(UUID userId, org.springframework.web.multipart.MultipartFile file);

    UserResponse removePhoto(UUID userId);

    UserPhoto getPhoto(UUID userId);

    /** Octets et type MIME d'une photo de profil. */
    record UserPhoto(byte[] bytes, String contentType) { }

    /** Remplace les rôles applicatifs de l'utilisateur (Keycloak d'abord, puis miroir local) — ADMIN uniquement. */
    UserResponse updateRoles(UUID userId, UUID actingAdminId, java.util.Set<sn.diafoune.allo_dakar.entities.enums.RoleType> roles);
}
