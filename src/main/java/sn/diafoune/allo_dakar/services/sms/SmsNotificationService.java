package sn.diafoune.allo_dakar.services.sms;

import lombok.RequiredArgsConstructor;
import sn.diafoune.allo_dakar.commons.utils.PhoneNumbers;
import sn.diafoune.allo_dakar.exceptions.BadRequestException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import sn.diafoune.allo_dakar.commons.configs.SmsProperties;
import sn.diafoune.allo_dakar.entities.User;

import java.util.concurrent.CompletableFuture;

/**
 * Envoie un SMS au numéro de téléphone d'un utilisateur. Sans effet si les SMS sont désactivés ou
 * si l'utilisateur n'a pas de numéro valide. L'envoi se fait APRÈS le commit de la transaction en
 * cours (pas de SMS pour une opération annulée) et en tâche de fond : une panne du fournisseur
 * n'affecte jamais la réservation ni la requête de l'utilisateur.
 */
@Service
@RequiredArgsConstructor
public class SmsNotificationService {

    private static final Logger log = LoggerFactory.getLogger(SmsNotificationService.class);
    private static final int MAX_LENGTH = 300;

    private final SmsProperties properties;
    private final SmsSender sender;

    public void send(User user, String message) {
        if (!properties.enabled() || user == null) {
            return;
        }
        String phone = normalize(user.getPhone());
        if (phone == null) {
            return;
        }
        String text = message.length() > MAX_LENGTH ? message.substring(0, MAX_LENGTH - 1) + "…" : message;
        Runnable task = () -> CompletableFuture.runAsync(() -> {
            try {
                sender.send(phone, text);
            } catch (Exception ex) {
                log.warn("SMS_FAILED vers {} : {}", LoggingSmsSender.mask(phone), ex.getMessage());
            }
        });
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }

    /**
     * Envoi SYNCHRONE à un numéro libre (réponse du service client à un visiteur sans compte) : contrairement
     * à {@link #send}, l'échec remonte à l'appelant pour qu'il n'enregistre pas une réponse jamais partie.
     */
    public void sendNow(String rawPhone, String message) {
        if (!properties.enabled()) {
            throw new BadRequestException("L'envoi de SMS n'est pas activé sur la plateforme");
        }
        String phone = normalize(rawPhone);
        if (phone == null) {
            throw new BadRequestException("Numéro de téléphone invalide");
        }
        try {
            sender.send(phone, message.length() > MAX_LENGTH ? message.substring(0, MAX_LENGTH - 1) + "…" : message);
        } catch (Exception ex) {
            log.warn("SMS_FAILED vers {} : {}", LoggingSmsSender.mask(phone), ex.getMessage());
            throw new BadRequestException("L'envoi du SMS a échoué. Réessayez dans un instant.");
        }
    }

    String normalize(String raw) {
        return PhoneNumbers.normalize(raw, properties.defaultCountryCode());
    }
}
