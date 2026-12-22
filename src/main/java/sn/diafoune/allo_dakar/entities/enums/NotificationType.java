package sn.diafoune.allo_dakar.entities.enums;

public enum NotificationType {
    BOOKING_CREATED,
    BOOKING_CONFIRMED,
    BOOKING_CANCELLED,
    PAYMENT_SUCCESS,
    PAYMENT_FAILED,
    DRIVER_VERIFIED,
    DRIVER_VERIFICATION_REJECTED,
    REVIEW_RECEIVED,
    REPORT_HANDLED,
    /** Alerte pour les administrateurs : de l'argent est à rembourser à un passager. */
    REFUND_DUE
}
