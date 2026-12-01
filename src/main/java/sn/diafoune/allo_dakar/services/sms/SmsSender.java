package sn.diafoune.allo_dakar.services.sms;

/** Envoi d'un SMS à un numéro au format international (E.164, ex. +221771234567). */
public interface SmsSender {

    void send(String toE164, String message);
}
