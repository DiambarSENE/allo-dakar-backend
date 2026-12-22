package sn.diafoune.allo_dakar.repositories;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import sn.diafoune.allo_dakar.entities.User;

import java.util.Optional;
import java.util.UUID;

public interface UserRepository extends JpaRepository<User, UUID> {

    @EntityGraph(attributePaths = "roles")
    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    boolean existsByPhone(String phone);

    Optional<User> findByPhone(String phone);

    /** Nombre de comptes actifs portant le rôle demandé. DISTINCT évite les doublons
     * si un utilisateur possède plusieurs rôles. */
    @org.springframework.data.jpa.repository.Query("""
            select count(distinct u.id)
            from User u
            join u.roles r
            where r.name = :role
              and u.status = sn.diafoune.allo_dakar.entities.enums.UserStatus.ACTIVE
            """)
    long countActiveByRole(@org.springframework.data.repository.query.Param("role") sn.diafoune.allo_dakar.entities.enums.RoleType role);

    /** Comptes actifs portant l'un des rôles demandés (ex. l'équipe à alerter), sans doublon. */
    @org.springframework.data.jpa.repository.Query("""
            select distinct u
            from User u
            join u.roles r
            where r.name in :roles
              and u.status = sn.diafoune.allo_dakar.entities.enums.UserStatus.ACTIVE
            """)
    java.util.List<User> findActiveByRoles(@org.springframework.data.repository.query.Param("roles") java.util.Collection<sn.diafoune.allo_dakar.entities.enums.RoleType> roles);

    /** Utilisé pour retrouver le compte local à partir du "sub" d'un token Keycloak si besoin. */
    java.util.Optional<User> findByKeycloakId(String keycloakId);

    /** §43 "Rechercher un utilisateur" (service client) — recherche insensible à la casse sur email/prénom/nom. */
    @org.springframework.data.jpa.repository.Query(
            "SELECT u FROM User u WHERE lower(u.email) LIKE lower(concat('%', :search, '%')) "
                    + "OR lower(u.firstName) LIKE lower(concat('%', :search, '%')) "
                    + "OR lower(u.lastName) LIKE lower(concat('%', :search, '%'))")
    org.springframework.data.domain.Page<User> search(String search, org.springframework.data.domain.Pageable pageable);

    // --- Photo de profil : colonne bytea lue/écrite à part (jamais chargée avec l'entité) ---

    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true, flushAutomatically = true)
    @org.springframework.data.jpa.repository.Query(
            value = "update users set photo = :photo, photo_content_type = :type, photo_updated_at = :now where id = :id",
            nativeQuery = true)
    int updatePhoto(@org.springframework.data.repository.query.Param("id") UUID id,
                    @org.springframework.data.repository.query.Param("photo") byte[] photo,
                    @org.springframework.data.repository.query.Param("type") String type,
                    @org.springframework.data.repository.query.Param("now") java.time.Instant now);

    @org.springframework.data.jpa.repository.Modifying(clearAutomatically = true, flushAutomatically = true)
    @org.springframework.data.jpa.repository.Query(
            value = "update users set photo = null, photo_content_type = null, photo_updated_at = null where id = :id",
            nativeQuery = true)
    int clearPhoto(@org.springframework.data.repository.query.Param("id") UUID id);

    @org.springframework.data.jpa.repository.Query(value = "select photo from users where id = :id", nativeQuery = true)
    byte[] findPhotoBytes(@org.springframework.data.repository.query.Param("id") UUID id);
}
