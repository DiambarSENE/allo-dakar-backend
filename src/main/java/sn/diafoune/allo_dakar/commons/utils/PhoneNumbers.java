package sn.diafoune.allo_dakar.commons.utils;

/** Normalisation des numéros de téléphone au format international E.164 (ex. +221771234567). */
public final class PhoneNumbers {

    private PhoneNumbers() {
    }

    /**
     * « 77 123 45 67 », « 0022177… », « +221 77… », « 221771234567 » → « +221771234567 ».
     * Un numéro local à 9 chiffres reçoit l'indicatif par défaut ; retourne null si le numéro est invalide.
     */
    public static String normalize(String raw, String defaultCountryCode) {
        if (raw == null) {
            return null;
        }
        String digits = raw.replaceAll("[\\s.\\-()]", "");
        if (digits.startsWith("+")) {
            return digits.substring(1).matches("\\d{8,15}") ? digits : null;
        }
        if (digits.startsWith("00")) {
            digits = digits.substring(2);
            return digits.matches("\\d{8,15}") ? "+" + digits : null;
        }
        if (digits.matches("\\d{9}")) {
            return "+" + defaultCountryCode + digits;
        }
        if (digits.startsWith(defaultCountryCode) && digits.matches("\\d{8,15}")) {
            return "+" + digits;
        }
        return null;
    }
}
