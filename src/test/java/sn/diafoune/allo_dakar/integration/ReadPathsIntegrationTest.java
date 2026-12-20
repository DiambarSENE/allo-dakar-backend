package sn.diafoune.allo_dakar.integration;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import sn.diafoune.allo_dakar.entities.Booking;
import sn.diafoune.allo_dakar.entities.DriverProfile;
import sn.diafoune.allo_dakar.entities.Review;
import sn.diafoune.allo_dakar.entities.Role;
import sn.diafoune.allo_dakar.entities.Trip;
import sn.diafoune.allo_dakar.entities.User;
import sn.diafoune.allo_dakar.entities.Vehicle;
import sn.diafoune.allo_dakar.entities.enums.DriverVerificationStatus;
import sn.diafoune.allo_dakar.entities.enums.PaymentMethod;
import sn.diafoune.allo_dakar.entities.enums.ReportReason;
import sn.diafoune.allo_dakar.entities.enums.RoleType;
import sn.diafoune.allo_dakar.entities.enums.TripStatus;
import sn.diafoune.allo_dakar.entities.enums.UserStatus;
import sn.diafoune.allo_dakar.entities.enums.VehicleType;
import sn.diafoune.allo_dakar.repositories.BookingRepository;
import sn.diafoune.allo_dakar.repositories.DriverProfileRepository;
import sn.diafoune.allo_dakar.repositories.ReviewRepository;
import sn.diafoune.allo_dakar.repositories.RoleRepository;
import sn.diafoune.allo_dakar.repositories.TripRepository;
import sn.diafoune.allo_dakar.repositories.UserRepository;
import sn.diafoune.allo_dakar.repositories.VehicleRepository;
import sn.diafoune.allo_dakar.services.interfaces.AdminService;
import sn.diafoune.allo_dakar.services.interfaces.BookingService;
import sn.diafoune.allo_dakar.services.interfaces.DisputeService;
import sn.diafoune.allo_dakar.services.interfaces.PaymentService;
import sn.diafoune.allo_dakar.services.interfaces.ReportService;
import sn.diafoune.allo_dakar.services.interfaces.ReviewService;
import sn.diafoune.allo_dakar.services.interfaces.TripService;
import sn.diafoune.allo_dakar.services.interfaces.VehicleService;
import sn.diafoune.allo_dakar.services.interfaces.VerificationService;
import sn.diafoune.allo_dakar.web.dtos.booking.BookingResponse;
import sn.diafoune.allo_dakar.web.dtos.booking.CreateBookingRequest;
import sn.diafoune.allo_dakar.web.dtos.payment.CreatePaymentRequest;
import sn.diafoune.allo_dakar.web.dtos.report.CreateReportRequest;
import sn.diafoune.allo_dakar.web.dtos.trip.TripSearchRequest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Filet de sécurité contre la régression « LazyInitializationException » (déjà rencontrée plusieurs
 * fois : open-in-view est désactivé, donc tout mapper qui traverse une association LAZY doit tourner
 * dans une transaction). Le test insère un jeu de données complet (conducteur, véhicule, trajet,
 * réservation, paiement, avis, signalement) puis appelle chaque méthode de lecture des services DEPUIS
 * L'EXTÉRIEUR d'une transaction, exactement comme le fait un contrôleur. Tous les échecs sont
 * rapportés ensemble pour corriger en une fois.
 */
@Testcontainers
@SpringBootTest
@ActiveProfiles("test")
class ReadPathsIntegrationTest {

    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:17-alpine")
            .withDatabaseName("allo_dakar_test")
            .withUsername("allo_dakar_test")
            .withPassword("allo_dakar_test");

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired private TripService tripService;
    @Autowired private BookingService bookingService;
    @Autowired private PaymentService paymentService;
    @Autowired private ReviewService reviewService;
    @Autowired private ReportService reportService;
    @Autowired private VehicleService vehicleService;
    @Autowired private AdminService adminService;
    @Autowired private DisputeService disputeService;
    @Autowired private VerificationService verificationService;

    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private DriverProfileRepository driverProfileRepository;
    @Autowired private VehicleRepository vehicleRepository;
    @Autowired private TripRepository tripRepository;
    @Autowired private BookingRepository bookingRepository;
    @Autowired private ReviewRepository reviewRepository;

    private final List<String> failures = new ArrayList<>();

    @Test
    void toutesLesLecturesFonctionnentHorsTransaction() {
        Role passengerRole = roleRepository.findByName(RoleType.PASSENGER).orElseThrow();
        long tag = System.nanoTime();

        User driverUser = userRepository.save(User.builder()
                .firstName("Ousmane").lastName("Ba").email("rp-driver-" + tag + "@allodakar.sn")
                .phone("77" + tag % 10_000_000).keycloakId(UUID.randomUUID().toString())
                .status(UserStatus.ACTIVE).roles(Set.of(passengerRole)).build());
        DriverProfile driver = driverProfileRepository.save(DriverProfile.builder()
                .user(driverUser).licenseNumber("LIC-" + tag)
                .licenseExpiryDate(LocalDate.now().plusYears(2))
                .verificationStatus(DriverVerificationStatus.VERIFIED).build());
        Vehicle vehicle = vehicleRepository.save(Vehicle.builder()
                .driver(driver).brand("Toyota").model("Corolla")
                .registrationNumber("DK-" + tag + "-R").numberOfSeats(5)
                .vehicleType(VehicleType.SEDAN).build());
        Trip trip = tripRepository.save(Trip.builder()
                .driver(driver).vehicle(vehicle)
                .departureCity("Dakar").destinationCity("Thiès")
                .departureDate(LocalDate.now().plusDays(3)).departureTime(LocalTime.of(9, 0))
                .pricePerSeat(BigDecimal.valueOf(3000))
                .totalSeats(5).availableSeats(5)
                .status(TripStatus.PUBLISHED).build());
        User passenger = userRepository.save(User.builder()
                .firstName("Awa").lastName("Ndiaye").email("rp-pax-" + tag + "@allodakar.sn")
                .phone("78" + tag % 10_000_000).keycloakId(UUID.randomUUID().toString())
                .status(UserStatus.ACTIVE).roles(Set.of(passengerRole)).build());

        BookingResponse booking = bookingService.create(passenger.getId(), new CreateBookingRequest(trip.getId(), 2));
        Booking bookingEntity = bookingRepository.findById(booking.id()).orElseThrow();
        reviewRepository.save(Review.builder().trip(trip).booking(bookingEntity)
                .author(passenger).targetUser(driverUser).rating(5).comment("Très bien").build());

        Pageable page = PageRequest.of(0, 20);
        UUID driverId = driverUser.getId();
        UUID passengerId = passenger.getId();

        // --- Trajets
        check("trips.search (sans critère)", () -> tripService.search(new TripSearchRequest(null, null, null, null, null, null, null, null), page));
        check("trips.search (deux sens)", () -> tripService.search(new TripSearchRequest("Dakar", "Thiès", null, null, null, null, null, true), page));
        check("trips.getById", () -> tripService.getById(trip.getId()));
        check("trips.listMine", () -> tripService.listMine(driverId, page));
        check("trips.listPassengers", () -> tripService.listPassengers(trip.getId(), driverId, false));
        check("vehicles.listMine", () -> vehicleService.listMine(driverId));

        // --- Réservations
        check("bookings.getById", () -> bookingService.getById(booking.id(), passengerId));
        check("bookings.getByIdForStaff", () -> bookingService.getByIdForStaff(booking.id()));
        check("bookings.listMine", () -> bookingService.listMine(passengerId, page));
        check("bookings.listForDriver", () -> bookingService.listForDriver(driverId, page));

        // --- Paiements (le provider « mock » traite MOBILE_MONEY ; CASH exige Wave / Orange Money pour les frais)
        var payment = paymentService.initiate(passengerId, new CreatePaymentRequest(booking.id(), PaymentMethod.MOBILE_MONEY));
        check("payments.getById", () -> paymentService.getById(payment.id(), passengerId));
        check("payments.listMine", () -> paymentService.listMine(passengerId, page));
        check("payments.availableMethods", () -> paymentService.availableMethods());

        // --- Avis et signalements
        check("reviews.listForUser", () -> reviewService.listForUser(driverId, page));
        check("reviews.listWrittenBy", () -> reviewService.listWrittenBy(passengerId, page));
        check("reviews.listAll", () -> reviewService.listAll(page));
        reportService.create(passengerId, new CreateReportRequest(driverId, trip.getId(), null, null, ReportReason.OTHER, "test"));
        check("reports.listMine", () -> reportService.listMine(passengerId, page));
        check("reports.listAll", () -> reportService.listAll(page));

        // --- Administration / service client
        check("admin.listUsers", () -> adminService.listUsers(page));
        check("admin.listAllTrips", () -> adminService.listAllTrips(page));
        check("admin.listAllBookings", () -> adminService.listAllBookings(page));
        check("admin.listAllPayments", () -> adminService.listAllPayments(page));
        check("disputes.listAll", () -> disputeService.listAll(page));
        check("verifications.listPending", () -> verificationService.listPending(page));

        assertThat(failures)
                .as("Méthodes de lecture en échec (LazyInitializationException probable : ajouter @Transactional(readOnly = true))")
                .isEmpty();
    }

    private void check(String name, ThrowingCallable call) {
        try {
            call.call();
        } catch (Throwable ex) {
            failures.add(name + " → " + ex.getClass().getSimpleName() + ": " + ex.getMessage());
        }
    }
}
