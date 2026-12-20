package sn.diafoune.allo_dakar.entities;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import sn.diafoune.allo_dakar.entities.enums.BookingStatus;
import sn.diafoune.allo_dakar.entities.enums.PaymentMethod;
import sn.diafoune.allo_dakar.entities.enums.PaymentStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@Entity
@Table(
        name = "bookings",
        uniqueConstraints = @UniqueConstraint(name = "uk_bookings_reference", columnNames = "booking_reference"),
        indexes = {
                @Index(name = "idx_bookings_passenger", columnList = "passenger_id"),
                @Index(name = "idx_bookings_trip", columnList = "trip_id")
        }
)
@NoArgsConstructor
@AllArgsConstructor
@Builder
@EqualsAndHashCode(callSuper = true)
public class Booking extends BaseEntity {

    @Column(name = "booking_reference", nullable = false, length = 30)
    private String bookingReference;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "trip_id", nullable = false)
    private Trip trip;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "passenger_id", nullable = false)
    private User passenger;

    @Column(nullable = false)
    private int numberOfSeats;

    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal unitPrice;

    /** Frais de réservation de la plateforme (une fois par réservation). Inclus dans totalAmount. */
    @Column(nullable = false, precision = 10, scale = 2)
    @Builder.Default
    private BigDecimal reservationFee = BigDecimal.ZERO;

    /** Montant à rembourser au passager après annulation d'une réservation payée (0 sinon). */
    @Column(nullable = false, precision = 10, scale = 2)
    @Builder.Default
    private BigDecimal refundAmount = BigDecimal.ZERO;

    /** Date à laquelle le remboursement a réellement été versé au passager (null = encore à rembourser). */
    private java.time.Instant refundedAt;

    /** Référence de la transaction de remboursement (Wave / Orange Money), saisie par l'administrateur. */
    @Column(length = 100)
    private String refundReference;

    /** Montant total dû = prix du trajet (places × unitPrice) + frais de réservation. */
    @Column(nullable = false, precision = 10, scale = 2)
    private BigDecimal totalAmount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private BookingStatus status = BookingStatus.PENDING;

    /**
     * Dénormalisation volontaire du statut de paiement agrégé pour éviter un JOIN systématique
     * lors des listes de réservations. La source de vérité reste Payment.status.
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @Builder.Default
    private PaymentStatus paymentStatus = PaymentStatus.PENDING;

    /**
     * Façon dont le passager règle le trajet, fixée au paiement. CASH : seuls les frais de réservation
     * sont payés en ligne, le prix du trajet est remis en espèces au conducteur. Null tant que rien n'est choisi.
     */
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private PaymentMethod paymentMethod;

    @Column(nullable = false)
    private Instant bookedAt;

    private Instant confirmedAt;
    private Instant cancelledAt;
    private Instant completedAt;

    @Column(length = 500)
    private String cancellationReason;

    @OneToMany(mappedBy = "booking", cascade = CascadeType.ALL)
    @Builder.Default
    private List<Payment> payments = new ArrayList<>();
}
