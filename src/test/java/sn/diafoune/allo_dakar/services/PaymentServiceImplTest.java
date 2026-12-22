package sn.diafoune.allo_dakar.services;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import sn.diafoune.allo_dakar.entities.Booking;
import sn.diafoune.allo_dakar.entities.Payment;
import sn.diafoune.allo_dakar.entities.Trip;
import sn.diafoune.allo_dakar.entities.User;
import sn.diafoune.allo_dakar.entities.enums.BookingStatus;
import sn.diafoune.allo_dakar.entities.enums.NotificationType;
import sn.diafoune.allo_dakar.entities.enums.PaymentMethod;
import sn.diafoune.allo_dakar.entities.enums.PaymentStatus;
import sn.diafoune.allo_dakar.exceptions.BusinessException;
import sn.diafoune.allo_dakar.mappers.PaymentMapper;
import sn.diafoune.allo_dakar.repositories.BookingRepository;
import sn.diafoune.allo_dakar.repositories.PaymentRepository;
import sn.diafoune.allo_dakar.services.impl.PaymentServiceImpl;
import sn.diafoune.allo_dakar.services.interfaces.BookingService;
import sn.diafoune.allo_dakar.services.interfaces.NotificationService;
import sn.diafoune.allo_dakar.services.interfaces.UserService;
import sn.diafoune.allo_dakar.services.payment.PaymentProvider;
import sn.diafoune.allo_dakar.web.dtos.payment.CreatePaymentRequest;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Couvre §44 "Paiement" : SUCCESS -> Booking CONFIRMED (via confirmAfterPayment), FAILED ->
 * réservation non confirmée.
 */
@ExtendWith(MockitoExtension.class)
class PaymentServiceImplTest {

    @Mock private PaymentRepository paymentRepository;
    @Mock private BookingRepository bookingRepository;
    @Mock private UserService userService;
    @Mock private BookingService bookingService;
    @Mock private PaymentMapper paymentMapper;
    @Mock private NotificationService notificationService;

    private UUID userId;
    private Booking booking;
    private User user;

    @BeforeEach
    void setUp() {
        userId = UUID.randomUUID();
        user = User.builder().build();
        user.setId(userId);

        booking = Booking.builder()
                .passenger(user)
                .status(BookingStatus.PENDING)
                .totalAmount(BigDecimal.valueOf(5000))
                .build();
        booking.setId(UUID.randomUUID());

        lenient().when(userService.getEntityById(userId)).thenReturn(user);
        lenient().when(bookingRepository.findById(booking.getId())).thenReturn(Optional.of(booking));
        lenient().when(bookingRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(paymentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void paiementReussiConfirmeLaReservation() {
        PaymentProvider successProvider = new PaymentProvider() {
            @Override
            public boolean supports(PaymentMethod method) {
                return true;
            }

            @Override
            public void execute(Payment payment) {
                payment.setStatus(PaymentStatus.SUCCESS);
                payment.setPaidAt(Instant.now());
            }
        };
        PaymentServiceImpl service = new PaymentServiceImpl(paymentRepository, bookingRepository,
                userService, bookingService, paymentMapper, notificationService, List.of(successProvider));

        CreatePaymentRequest request = new CreatePaymentRequest(booking.getId(), PaymentMethod.MOBILE_MONEY);
        service.initiate(userId, request);

        verify(bookingService).confirmAfterPayment(booking.getId());
        assertThat(booking.getPaymentStatus()).isEqualTo(PaymentStatus.SUCCESS);
    }

    @Test
    void paiementEchoueNeConfirmePasLaReservation() {
        PaymentProvider failingProvider = new PaymentProvider() {
            @Override
            public boolean supports(PaymentMethod method) {
                return true;
            }

            @Override
            public void execute(Payment payment) {
                payment.setStatus(PaymentStatus.FAILED);
                payment.setFailureReason("Solde insuffisant");
            }
        };
        PaymentServiceImpl service = new PaymentServiceImpl(paymentRepository, bookingRepository,
                userService, bookingService, paymentMapper, notificationService, List.of(failingProvider));

        CreatePaymentRequest request = new CreatePaymentRequest(booking.getId(), PaymentMethod.MOBILE_MONEY);
        service.initiate(userId, request);

        verify(bookingService, never()).confirmAfterPayment(any());
        assertThat(booking.getPaymentStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(booking.getStatus()).isEqualTo(BookingStatus.PENDING);
    }

    // ---- Moyens de paiement choisis par le conducteur

    /** Fournisseur de test : ne doit jamais être appelé (les espèces ne passent pas par un fournisseur). */
    private PaymentProvider providerQuiNeDoitPasEtreAppele() {
        return new PaymentProvider() {
            @Override
            public boolean supports(PaymentMethod method) {
                return true;
            }

            @Override
            public void execute(Payment payment) {
                throw new AssertionError("Le fournisseur ne doit pas être appelé");
            }
        };
    }

    private PaymentServiceImpl serviceAvec(PaymentProvider provider) {
        return new PaymentServiceImpl(paymentRepository, bookingRepository,
                userService, bookingService, paymentMapper, notificationService, List.of(provider));
    }

    private Trip tripAcceptant(PaymentMethod... methods) {
        return Trip.builder().acceptedPaymentMethods(new LinkedHashSet<>(Set.of(methods))).build();
    }

    @Test
    void refuseUnMoyenQueLeConducteurNAccepteQueLesEspeces() {
        booking.setTrip(tripAcceptant(PaymentMethod.CASH));
        PaymentServiceImpl service = serviceAvec(providerQuiNeDoitPasEtreAppele());

        assertThatThrownBy(() -> service.initiate(userId, new CreatePaymentRequest(booking.getId(), PaymentMethod.WAVE)))
                .isInstanceOf(BusinessException.class);

        verify(bookingService, never()).confirmAfterPayment(any());
        verify(bookingService, never()).confirmCashBooking(any());
    }

    @Test
    void paiementEnEspecesConfirmeLaReservationSansFournisseur() {
        booking.setTrip(tripAcceptant(PaymentMethod.CASH, PaymentMethod.WAVE));
        PaymentServiceImpl service = serviceAvec(providerQuiNeDoitPasEtreAppele());

        service.initiate(userId, new CreatePaymentRequest(booking.getId(), PaymentMethod.CASH));

        ArgumentCaptor<Payment> saved = ArgumentCaptor.forClass(Payment.class);
        verify(paymentRepository).save(saved.capture());
        assertThat(saved.getValue().getPaymentMethod()).isEqualTo(PaymentMethod.CASH);
        assertThat(saved.getValue().getStatus()).isEqualTo(PaymentStatus.PENDING);
        verify(bookingService).confirmCashBooking(booking.getId());
        verify(bookingService, never()).confirmAfterPayment(any());
    }

    @Test
    void lePassagerNeVoitQueLesMoyensAcceptesParLeConducteur() {
        booking.setTrip(tripAcceptant(PaymentMethod.CASH, PaymentMethod.ORANGE_MONEY));
        PaymentProvider waveEtOrangeMoney = new PaymentProvider() {
            @Override
            public boolean supports(PaymentMethod method) {
                return method == PaymentMethod.WAVE || method == PaymentMethod.ORANGE_MONEY;
            }

            @Override
            public void execute(Payment payment) {
            }
        };
        PaymentServiceImpl service = serviceAvec(waveEtOrangeMoney);

        List<PaymentMethod> proposes = service.availableMethods(booking.getId(), userId);

        assertThat(proposes).containsExactly(PaymentMethod.CASH, PaymentMethod.ORANGE_MONEY);
    }

    // ---- Espèces : seuls les frais sont payés en ligne ; Wave / Orange Money : l'intégralité

    /** Fournisseur de test qui accepte tout et enregistre le paiement reçu. */
    private PaymentProvider providerQuiCapture(List<Payment> recus) {
        return new PaymentProvider() {
            @Override
            public boolean supports(PaymentMethod method) {
                return true;
            }

            @Override
            public void execute(Payment payment) {
                recus.add(payment);
                payment.setStatus(PaymentStatus.PROCESSING);
            }
        };
    }

    @Test
    void especesAvecFraisNeFaitPayerEnLigneQueLesFrais() {
        booking.setReservationFee(BigDecimal.valueOf(500));
        booking.setTrip(tripAcceptant(PaymentMethod.CASH));
        List<Payment> recus = new java.util.ArrayList<>();

        serviceAvec(providerQuiCapture(recus))
                .initiate(userId, new CreatePaymentRequest(booking.getId(), PaymentMethod.CASH, PaymentMethod.WAVE));

        assertThat(recus).singleElement().satisfies(p -> {
            assertThat(p.getAmount()).isEqualByComparingTo("500");
            assertThat(p.getPaymentMethod()).isEqualTo(PaymentMethod.WAVE);
        });
        assertThat(booking.getPaymentMethod()).isEqualTo(PaymentMethod.CASH);
        verify(bookingService, never()).confirmCashBooking(any());
    }

    @Test
    void especesAvecFraisExigeUnMoyenEnLignePourLesFrais() {
        booking.setReservationFee(BigDecimal.valueOf(500));
        booking.setTrip(tripAcceptant(PaymentMethod.CASH));

        assertThatThrownBy(() -> serviceAvec(providerQuiNeDoitPasEtreAppele())
                .initiate(userId, new CreatePaymentRequest(booking.getId(), PaymentMethod.CASH)))
                .isInstanceOf(BusinessException.class);
        verify(bookingService, never()).confirmCashBooking(any());
    }

    // ---- Paiement arrivé après l'expiration de la réservation

    private Payment paiementEnRetard() {
        booking.setBookingReference("BK-1");
        return Payment.builder().booking(booking).user(user).amount(BigDecimal.valueOf(500))
                .paymentMethod(PaymentMethod.WAVE).status(PaymentStatus.PROCESSING)
                .paymentReference("PAY-1").transactionId("TX1").build();
    }

    @Test
    void unPaiementApresExpirationEstAjouteAuxRemboursementsEtLEquipeEstPrevenue() {
        booking.setStatus(BookingStatus.EXPIRED);
        Payment late = paiementEnRetard();
        when(paymentRepository.findByTransactionId("TX1")).thenReturn(Optional.of(late));

        serviceAvec(providerQuiNeDoitPasEtreAppele()).completeByTransactionId("TX1", true, null, null);

        verify(bookingService, never()).confirmAfterPayment(any());
        assertThat(late.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
        assertThat(booking.getRefundAmount()).isEqualByComparingTo("500");
        assertThat(booking.getPaymentStatus()).isEqualTo(PaymentStatus.REFUNDED);
        verify(notificationService).notifyStaff(eq(NotificationType.REFUND_DUE), anyString(), anyString());
        verify(notificationService).notify(eq(user), eq(NotificationType.BOOKING_CANCELLED), anyString(), anyString());
    }

    @Test
    void siUnRemboursementEstDejaVerseOnNeToucheQueLAlerte() {
        booking.setStatus(BookingStatus.EXPIRED);
        booking.setRefundAmount(BigDecimal.valueOf(1000));
        booking.setRefundedAt(Instant.now());
        Payment late = paiementEnRetard();
        when(paymentRepository.findByTransactionId("TX1")).thenReturn(Optional.of(late));

        serviceAvec(providerQuiNeDoitPasEtreAppele()).completeByTransactionId("TX1", true, null, null);

        assertThat(booking.getRefundAmount()).isEqualByComparingTo("1000");
        verify(notificationService).notifyStaff(eq(NotificationType.REFUND_DUE), anyString(), anyString());
    }

    @Test
    void waveFaitPayerLIntegralite() {
        booking.setReservationFee(BigDecimal.valueOf(500));
        booking.setTrip(tripAcceptant(PaymentMethod.WAVE));
        List<Payment> recus = new java.util.ArrayList<>();

        serviceAvec(providerQuiCapture(recus))
                .initiate(userId, new CreatePaymentRequest(booking.getId(), PaymentMethod.WAVE));

        assertThat(recus).singleElement().satisfies(p -> assertThat(p.getAmount()).isEqualByComparingTo("5000"));
        assertThat(booking.getPaymentMethod()).isEqualTo(PaymentMethod.WAVE);
    }
}
