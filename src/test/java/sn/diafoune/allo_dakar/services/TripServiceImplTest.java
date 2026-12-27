package sn.diafoune.allo_dakar.services;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import sn.diafoune.allo_dakar.commons.configs.BusinessRuleProperties;
import sn.diafoune.allo_dakar.entities.DriverProfile;
import sn.diafoune.allo_dakar.entities.Trip;
import sn.diafoune.allo_dakar.entities.Vehicle;
import sn.diafoune.allo_dakar.entities.enums.DriverVerificationStatus;
import sn.diafoune.allo_dakar.entities.enums.PaymentMethod;
import sn.diafoune.allo_dakar.entities.enums.TripStatus;
import sn.diafoune.allo_dakar.exceptions.BadRequestException;
import sn.diafoune.allo_dakar.exceptions.BusinessException;
import sn.diafoune.allo_dakar.mappers.TripMapper;
import sn.diafoune.allo_dakar.repositories.TripRepository;
import sn.diafoune.allo_dakar.repositories.BookingRepository;
import sn.diafoune.allo_dakar.services.impl.TripServiceImpl;
import sn.diafoune.allo_dakar.services.interfaces.DriverService;
import sn.diafoune.allo_dakar.services.interfaces.VehicleService;
import sn.diafoune.allo_dakar.web.dtos.trip.CreateTripRequest;
import sn.diafoune.allo_dakar.web.dtos.trip.TripResponse;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Règle §48-1 : un conducteur non vérifié ne peut pas publier de trajet quand
 * app.business.driver-verification-required-to-publish=true (comportement par défaut).
 */
@ExtendWith(MockitoExtension.class)
class TripServiceImplTest {

    @Mock private TripRepository tripRepository;
    @Mock private BookingRepository bookingRepository;
    @Mock private sn.diafoune.allo_dakar.services.interfaces.BookingService bookingService;
    @Mock private DriverService driverService;
    @Mock private VehicleService vehicleService;
    @Mock private TripMapper tripMapper;

    private UUID driverUserId;
    private DriverProfile driverProfile;
    private Trip draftTrip;

    private TripServiceImpl buildService(boolean verificationRequired) {
        BusinessRuleProperties props = new BusinessRuleProperties(verificationRequired, java.math.BigDecimal.valueOf(500));
        return new TripServiceImpl(tripRepository, bookingRepository, driverService, vehicleService, tripMapper, props, bookingService);
    }

    private void setUpCommon() {
        driverUserId = UUID.randomUUID();
        driverProfile = DriverProfile.builder().build();
        driverProfile.setId(UUID.randomUUID());

        Vehicle vehicle = Vehicle.builder().driver(driverProfile).numberOfSeats(4).build();
        vehicle.setId(UUID.randomUUID());

        draftTrip = Trip.builder()
                .driver(driverProfile)
                .vehicle(vehicle)
                .status(TripStatus.DRAFT)
                .departureDate(LocalDate.now().plusDays(2))
                .departureTime(LocalTime.of(8, 0))
                .pricePerSeat(BigDecimal.TEN)
                .totalSeats(4)
                .availableSeats(4)
                .build();
        draftTrip.setId(UUID.randomUUID());

        lenient().when(driverService.getOrCreateForUser(driverUserId)).thenReturn(driverProfile);
        lenient().when(tripRepository.findById(draftTrip.getId())).thenReturn(java.util.Optional.of(draftTrip));
        lenient().when(tripRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(tripMapper.toResponse(any())).thenReturn(
                new TripResponse(null, null, null, null, null, null, null, null, null, null, null, null, 4, 4, null, null, TripStatus.PUBLISHED, null, null, null, null, 0));
    }

    @Test
    void refusePublicationSiConducteurNonVerifie() {
        setUpCommon();
        driverProfile.setVerificationStatus(DriverVerificationStatus.PENDING);
        TripServiceImpl service = buildService(true);

        assertThatThrownBy(() -> service.publish(driverUserId, draftTrip.getId()))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    void autorisePublicationSiConducteurVerifie() {
        setUpCommon();
        driverProfile.setVerificationStatus(DriverVerificationStatus.VERIFIED);
        TripServiceImpl service = buildService(true);

        assertThatCode(() -> service.publish(driverUserId, draftTrip.getId())).doesNotThrowAnyException();
    }

    @Test
    void autorisePublicationSiVerificationDesactiveeEnConfig() {
        setUpCommon();
        driverProfile.setVerificationStatus(DriverVerificationStatus.PENDING);
        TripServiceImpl service = buildService(false);

        assertThatCode(() -> service.publish(driverUserId, draftTrip.getId())).doesNotThrowAnyException();
    }

    // ---- Moyens de paiement choisis par le conducteur

    private CreateTripRequest createRequest(List<PaymentMethod> methods) {
        return new CreateTripRequest(UUID.randomUUID(), "Dakar", null, null, null, "Thiès", null, null, null,
                LocalDate.now().plusDays(2), LocalTime.of(8, 0), null, BigDecimal.TEN, 4, null, null, methods);
    }

    private Trip createAndCapture(List<PaymentMethod> methods) {
        setUpCommon();
        when(vehicleService.getEntityOwnedBy(any(), any())).thenReturn(draftTrip.getVehicle());
        buildService(false).create(driverUserId, createRequest(methods));
        ArgumentCaptor<Trip> captor = ArgumentCaptor.forClass(Trip.class);
        verify(tripRepository).save(captor.capture());
        return captor.getValue();
    }

    @Test
    void creationAvecEspecesEtWaveEnregistreLeChoixDuConducteur() {
        Trip saved = createAndCapture(List.of(PaymentMethod.CASH, PaymentMethod.WAVE));

        assertThat(saved.getAcceptedPaymentMethods())
                .containsExactlyInAnyOrder(PaymentMethod.CASH, PaymentMethod.WAVE, PaymentMethod.ORANGE_MONEY);
    }

    @Test
    void creationEnEspecesNeProposeQueLesEspeces() {
        Trip saved = createAndCapture(List.of(PaymentMethod.CASH));

        assertThat(saved.getAcceptedPaymentMethods()).containsExactly(PaymentMethod.CASH);
    }

    @Test
    void creationAvecOrangeMoneyLaisseLePassagerChoisirWaveOuOrangeMoney() {
        Trip saved = createAndCapture(List.of(PaymentMethod.ORANGE_MONEY));

        assertThat(saved.getAcceptedPaymentMethods())
                .containsExactlyInAnyOrder(PaymentMethod.WAVE, PaymentMethod.ORANGE_MONEY);
    }

    @Test
    void creationSansChoixConserveWaveEtOrangeMoney() {
        Trip saved = createAndCapture(null);

        assertThat(saved.getAcceptedPaymentMethods())
                .containsExactlyInAnyOrder(PaymentMethod.WAVE, PaymentMethod.ORANGE_MONEY);
    }

    @Test
    void creationRefuseUneListeVideDeMoyensDePaiement() {
        setUpCommon();
        when(vehicleService.getEntityOwnedBy(any(), any())).thenReturn(draftTrip.getVehicle());

        assertThatThrownBy(() -> buildService(false).create(driverUserId, createRequest(List.of())))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void creationRefuseUnMoyenQuiNEstPasUnChoixDuConducteur() {
        setUpCommon();
        when(vehicleService.getEntityOwnedBy(any(), any())).thenReturn(draftTrip.getVehicle());

        assertThatThrownBy(() -> buildService(false).create(driverUserId, createRequest(List.of(PaymentMethod.CARD))))
                .isInstanceOf(BadRequestException.class);
    }

    // ---- Modification d'un trajet déjà réservé

    private sn.diafoune.allo_dakar.web.dtos.trip.UpdateTripRequest updateRequest(BigDecimal price, String description) {
        return new sn.diafoune.allo_dakar.web.dtos.trip.UpdateTripRequest(null, null, null, null, null, price, description, null, null);
    }

    @Test
    void refuseLeChangementDePrixSiDesPassagersOntReserve() {
        setUpCommon();
        draftTrip.setStatus(TripStatus.PUBLISHED);
        when(bookingRepository.existsByTripIdAndStatusIn(eq(draftTrip.getId()), any())).thenReturn(true);

        assertThatThrownBy(() -> buildService(false)
                .update(driverUserId, draftTrip.getId(), updateRequest(BigDecimal.valueOf(20), null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("déjà réservé");
    }

    @Test
    void autoriseLaDescriptionSiDesPassagersOntReserve() {
        setUpCommon();
        draftTrip.setStatus(TripStatus.PUBLISHED);

        assertThatCode(() -> buildService(false)
                .update(driverUserId, draftTrip.getId(), updateRequest(null, "Climatisation, 1 bagage par personne")))
                .doesNotThrowAnyException();
        verify(bookingRepository, never()).existsByTripIdAndStatusIn(any(), any());
    }

    @Test
    void tolereUnPrixIdentiqueMemeAvecDesReservations() {
        setUpCommon();
        draftTrip.setStatus(TripStatus.PUBLISHED);

        assertThatCode(() -> buildService(false)
                .update(driverUserId, draftTrip.getId(), updateRequest(new BigDecimal("10.00"), null)))
                .doesNotThrowAnyException();
    }

    @Test
    void autoriseLeChangementDePrixSansReservation() {
        setUpCommon();
        draftTrip.setStatus(TripStatus.PUBLISHED);
        when(bookingRepository.existsByTripIdAndStatusIn(eq(draftTrip.getId()), any())).thenReturn(false);

        buildService(false).update(driverUserId, draftTrip.getId(), updateRequest(BigDecimal.valueOf(20), null));

        assertThat(draftTrip.getPricePerSeat()).isEqualByComparingTo("20");
    }
}
