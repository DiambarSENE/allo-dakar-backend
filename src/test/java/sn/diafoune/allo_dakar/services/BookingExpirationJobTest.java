package sn.diafoune.allo_dakar.services;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.transaction.PlatformTransactionManager;
import sn.diafoune.allo_dakar.commons.configs.BookingExpiryProperties;
import sn.diafoune.allo_dakar.entities.Booking;
import sn.diafoune.allo_dakar.entities.Payment;
import sn.diafoune.allo_dakar.entities.Trip;
import sn.diafoune.allo_dakar.entities.User;
import sn.diafoune.allo_dakar.entities.enums.BookingStatus;
import sn.diafoune.allo_dakar.entities.enums.NotificationType;
import sn.diafoune.allo_dakar.entities.enums.PaymentStatus;
import sn.diafoune.allo_dakar.repositories.BookingRepository;
import sn.diafoune.allo_dakar.repositories.PaymentRepository;
import sn.diafoune.allo_dakar.services.impl.BookingExpirationJob;
import sn.diafoune.allo_dakar.services.impl.SeatReservationService;
import sn.diafoune.allo_dakar.services.interfaces.NotificationService;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Expiration des réservations PENDING : places libérées, paiements clos, passager prévenu. */
@ExtendWith(MockitoExtension.class)
class BookingExpirationJobTest {

    @Mock private BookingRepository bookingRepository;
    @Mock private PaymentRepository paymentRepository;
    @Mock private SeatReservationService seatReservationService;
    @Mock private NotificationService notificationService;
    @Mock private PlatformTransactionManager transactionManager;

    private final Instant now = Instant.parse("2026-12-22T15:00:00Z");
    private Booking booking;
    private Trip trip;
    private User passenger;

    @BeforeEach
    void setUp() {
        trip = Trip.builder().build();
        trip.setId(UUID.randomUUID());
        passenger = User.builder().build();
        passenger.setId(UUID.randomUUID());
        booking = Booking.builder()
                .bookingReference("BK-TEST")
                .trip(trip)
                .passenger(passenger)
                .numberOfSeats(2)
                .status(BookingStatus.PENDING)
                .bookedAt(now.minus(Duration.ofMinutes(30)))
                .build();
        booking.setId(UUID.randomUUID());
    }

    private BookingExpirationJob job(boolean enabled) {
        return new BookingExpirationJob(bookingRepository, paymentRepository, seatReservationService,
                notificationService, new BookingExpiryProperties(enabled, 15), transactionManager);
    }

    private void givenExpirable() {
        when(bookingRepository.findExpirablePendingIds(any(), any(Pageable.class)))
                .thenReturn(List.of(booking.getId()));
        when(bookingRepository.findById(booking.getId())).thenReturn(java.util.Optional.of(booking));
    }

    @Test
    void uneReservationNonPayeeExpireEtLibereSesPlaces() {
        givenExpirable();
        when(bookingRepository.markExpired(eq(booking.getId()), eq(now), anyString())).thenReturn(1);
        Payment abandoned = Payment.builder().status(PaymentStatus.PROCESSING).build();
        Payment done = Payment.builder().status(PaymentStatus.SUCCESS).build();
        when(paymentRepository.findByBookingId(booking.getId())).thenReturn(List.of(abandoned, done));

        int expired = job(true).expirePendingBookings(now);

        assertThat(expired).isEqualTo(1);
        verify(seatReservationService).releaseSeats(trip.getId(), 2);
        verify(notificationService).notify(eq(passenger), eq(NotificationType.BOOKING_CANCELLED), anyString(), anyString());
        assertThat(abandoned.getStatus()).isEqualTo(PaymentStatus.FAILED);
        assertThat(done.getStatus()).isEqualTo(PaymentStatus.SUCCESS);
    }

    @Test
    void laFenetreDExpirationEstCalculeeAPartirDeMaintenant() {
        when(bookingRepository.findExpirablePendingIds(any(), any(Pageable.class))).thenReturn(List.of());

        job(true).expirePendingBookings(now);

        verify(bookingRepository).findExpirablePendingIds(eq(now.minus(Duration.ofMinutes(15))), any(Pageable.class));
    }

    @Test
    void uneReservationConfirmeeEntreTempsNEstPasTouchee() {
        givenExpirable();
        when(bookingRepository.markExpired(eq(booking.getId()), eq(now), anyString())).thenReturn(0);

        int expired = job(true).expirePendingBookings(now);

        assertThat(expired).isZero();
        verify(seatReservationService, never()).releaseSeats(any(), anyInt());
        verifyNoInteractions(notificationService);
    }

    @Test
    void uneReservationDejaConfirmeeEstIgnoree() {
        booking.setStatus(BookingStatus.CONFIRMED);
        givenExpirable();

        int expired = job(true).expirePendingBookings(now);

        assertThat(expired).isZero();
        verify(bookingRepository, never()).markExpired(any(), any(), any());
        verifyNoInteractions(seatReservationService, notificationService);
    }

    @Test
    void siLesPlacesNePeuventPasEtreLibereesLaReservationNExpirePasEtLesAutresContinuent() {
        UUID otherId = UUID.randomUUID();
        Trip otherTrip = Trip.builder().build();
        otherTrip.setId(UUID.randomUUID());
        Booking other = Booking.builder().bookingReference("BK-2").trip(otherTrip).passenger(passenger)
                .numberOfSeats(1).status(BookingStatus.PENDING).build();
        other.setId(otherId);
        when(bookingRepository.findExpirablePendingIds(any(), any(Pageable.class)))
                .thenReturn(List.of(booking.getId(), otherId));
        when(bookingRepository.findById(booking.getId())).thenReturn(java.util.Optional.of(booking));
        when(bookingRepository.findById(otherId)).thenReturn(java.util.Optional.of(other));
        when(bookingRepository.markExpired(any(), eq(now), anyString())).thenReturn(1);
        when(paymentRepository.findByBookingId(any())).thenReturn(List.of());
        doThrow(new ObjectOptimisticLockingFailureException(Trip.class, trip.getId()))
                .when(seatReservationService).releaseSeats(trip.getId(), 2);

        int expired = job(true).expirePendingBookings(now);

        assertThat(expired).isEqualTo(1); // seule la seconde a expiré
        verify(seatReservationService, times(3)).releaseSeats(trip.getId(), 2);
        verify(seatReservationService).releaseSeats(otherTrip.getId(), 1);
        verify(notificationService, times(1)).notify(any(), any(), anyString(), anyString());
    }

    @Test
    void tacheDesactiveeNeFaitRien() {
        int expired = job(false).expirePendingBookings(now);

        assertThat(expired).isZero();
        verifyNoInteractions(bookingRepository, seatReservationService, notificationService);
    }
}
