package sn.diafoune.allo_dakar.repositories;

import org.springframework.data.domain.Page;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import sn.diafoune.allo_dakar.entities.SupportMessage;
import java.util.UUID;

public interface SupportMessageRepository extends JpaRepository<SupportMessage, UUID> {
    Page<SupportMessage> findByUserIdOrderByCreatedAtAsc(UUID userId, Pageable pageable);
    Page<SupportMessage> findAllByOrderByCreatedAtDesc(Pageable pageable);

    /** Suppression de compte : le numéro de téléphone joint aux messages du titulaire est effacé. */
    @Modifying
    @Query("update SupportMessage m set m.phoneNumber = null where m.user.id = :userId")
    int clearPhoneNumbers(@Param("userId") UUID userId);

    /**
     * Utilisateurs connectés dont le dernier message n'a pas encore reçu de réponse du service client.
     * Les visiteurs sans compte sont exclus : ils n'ont pas de fil de discussion et se rappellent par téléphone.
     */
    @Query("""
            select count(distinct m.user.id) from SupportMessage m
            where m.fromStaff = false and m.user is not null
              and not exists (select 1 from SupportMessage s
                              where s.fromStaff = true and s.user = m.user and s.createdAt > m.createdAt)
            """)
    long countUsersAwaitingReply();

    /** Visiteurs sans compte (numéros distincts) dont les messages n'ont pas encore été traités. */
    @Query("select count(distinct m.phoneNumber) from SupportMessage m "
            + "where m.user is null and m.fromStaff = false and m.handledAt is null")
    long countGuestsToCall();

    @Modifying
    @Query("update SupportMessage m set m.handledAt = :now "
            + "where m.user is null and m.fromStaff = false and m.handledAt is null and m.phoneNumber = :phone")
    int markGuestMessagesHandled(@Param("phone") String phone, @Param("now") java.time.Instant now);
}
