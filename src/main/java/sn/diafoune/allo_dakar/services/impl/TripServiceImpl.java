package sn.diafoune.allo_dakar.services.impl;

import lombok.RequiredArgsConstructor;
import sn.diafoune.allo_dakar.services.interfaces.BookingService;
import sn.diafoune.allo_dakar.entities.enums.VehicleStatus;
import sn.diafoune.allo_dakar.entities.Booking;
import sn.diafoune.allo_dakar.exceptions.BadRequestException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import sn.diafoune.allo_dakar.commons.configs.BusinessRuleProperties;
import sn.diafoune.allo_dakar.commons.utils.DateUtils;
import sn.diafoune.allo_dakar.entities.DriverProfile;
import sn.diafoune.allo_dakar.entities.Trip;
import sn.diafoune.allo_dakar.entities.Vehicle;
import sn.diafoune.allo_dakar.entities.enums.DriverVerificationStatus;
import sn.diafoune.allo_dakar.entities.enums.PaymentMethod;
import sn.diafoune.allo_dakar.entities.enums.TripStatus;
import sn.diafoune.allo_dakar.entities.enums.BookingStatus;
import sn.diafoune.allo_dakar.exceptions.BusinessException;
import sn.diafoune.allo_dakar.exceptions.ErrorCode;
import sn.diafoune.allo_dakar.exceptions.ForbiddenException;
import sn.diafoune.allo_dakar.exceptions.ResourceNotFoundException;
import sn.diafoune.allo_dakar.mappers.TripMapper;
import sn.diafoune.allo_dakar.repositories.TripRepository;
import sn.diafoune.allo_dakar.repositories.BookingRepository;
import sn.diafoune.allo_dakar.repositories.TripSpecifications;
import sn.diafoune.allo_dakar.services.interfaces.DriverService;
import sn.diafoune.allo_dakar.services.interfaces.TripService;
import sn.diafoune.allo_dakar.services.interfaces.VehicleService;
import sn.diafoune.allo_dakar.web.dtos.trip.CreateTripRequest;
import sn.diafoune.allo_dakar.web.dtos.trip.TripResponse;
import sn.diafoune.allo_dakar.web.dtos.trip.TripPassengerResponse;
import sn.diafoune.allo_dakar.web.dtos.trip.TripSearchRequest;
import sn.diafoune.allo_dakar.web.dtos.trip.UpdateTripRequest;

import java.time.LocalDate;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class TripServiceImpl implements TripService {

    private static final Logger log = LoggerFactory.getLogger(TripServiceImpl.class);

    /** Moyens proposés quand le conducteur n'en choisit pas (anciennes versions de l'application). */
    /** Paiement mobile : un conducteur qui accepte Wave ou Orange Money accepte les deux. */
    private static final Set<PaymentMethod> MOBILE_MONEY_METHODS =
            EnumSet.of(PaymentMethod.WAVE, PaymentMethod.ORANGE_MONEY);

    private final TripRepository tripRepository;
    private final BookingRepository bookingRepository;
    private final DriverService driverService;
    private final VehicleService vehicleService;
    private final TripMapper tripMapper;
    private final BusinessRuleProperties businessRuleProperties;
    private final BookingService bookingService;

    @Override
    @Transactional
    public TripResponse create(UUID driverUserId, CreateTripRequest request) {
        DriverProfile driver = driverService.getOrCreateForUser(driverUserId);
        Vehicle vehicle = vehicleService.getEntityOwnedBy(request.vehicleId(), driver.getId());

        if (vehicle.getStatus() == VehicleStatus.INACTIVE || vehicle.getStatus() == VehicleStatus.MAINTENANCE) {
            throw new BusinessException(ErrorCode.BAD_REQUEST,
                    "Ce véhicule est désactivé : réactivez-le ou choisissez un autre véhicule");
        }

        if (request.totalSeats() > vehicle.getNumberOfSeats()) {
            throw new BusinessException(ErrorCode.BAD_REQUEST,
                    "Le nombre de places proposées dépasse la capacité du véhicule");
        }

        Trip trip = Trip.builder()
                .driver(driver)
                .vehicle(vehicle)
                .departureCity(request.departureCity())
                .departureAddress(request.departureAddress())
                .departureLatitude(request.departureLatitude())
                .departureLongitude(request.departureLongitude())
                .destinationCity(request.destinationCity())
                .destinationAddress(request.destinationAddress())
                .destinationLatitude(request.destinationLatitude())
                .destinationLongitude(request.destinationLongitude())
                .departureDate(request.departureDate())
                .departureTime(request.departureTime())
                .meetingPoint(request.meetingPoint())
                .pricePerSeat(request.pricePerSeat())
                .totalSeats(request.totalSeats())
                .availableSeats(request.totalSeats())
                .description(request.description())
                .rules(request.rules())
                .acceptedPaymentMethods(resolveAcceptedMethods(request.acceptedPaymentMethods()))
                .status(TripStatus.DRAFT)
                .build();

        return tripMapper.toResponse(tripRepository.save(trip));
    }

    @Override
    @Transactional
    public TripResponse update(UUID driverUserId, UUID tripId, UpdateTripRequest request) {
        Trip trip = getOwnedEntity(tripId, driverUserId);
        if (trip.getStatus() != TripStatus.DRAFT && trip.getStatus() != TripStatus.PUBLISHED) {
            throw new BusinessException(ErrorCode.TRIP_NOT_PUBLISHABLE,
                    "Ce trajet ne peut plus être modifié dans son état actuel");
        }

        // Des passagers ont déjà réservé (et parfois payé) selon ces conditions : on ne les change plus.
        // Les valeurs identiques sont tolérées (l'application renvoie tous les champs à chaque enregistrement).
        Set<PaymentMethod> requestedMethods = request.acceptedPaymentMethods() == null
                ? null : resolveAcceptedMethods(request.acceptedPaymentMethods());
        if (changesBookedConditions(trip, request, requestedMethods)
                && bookingRepository.existsByTripIdAndStatusIn(tripId,
                        EnumSet.of(BookingStatus.PENDING, BookingStatus.CONFIRMED))) {
            throw new BusinessException(ErrorCode.TRIP_NOT_PUBLISHABLE,
                    "Des passagers ont déjà réservé ce trajet : vous ne pouvez plus changer la date, l'heure, "
                            + "les adresses, le prix ni le moyen de paiement. Modifiez seulement la description et "
                            + "les consignes, ou annulez le trajet puis publiez-en un nouveau.");
        }

        if (request.departureAddress() != null) trip.setDepartureAddress(request.departureAddress());
        if (request.destinationAddress() != null) trip.setDestinationAddress(request.destinationAddress());
        if (request.departureDate() != null) trip.setDepartureDate(request.departureDate());
        if (request.departureTime() != null) trip.setDepartureTime(request.departureTime());
        if (request.meetingPoint() != null) trip.setMeetingPoint(request.meetingPoint());
        if (request.pricePerSeat() != null) trip.setPricePerSeat(request.pricePerSeat());
        if (request.description() != null) trip.setDescription(request.description());
        if (request.rules() != null) trip.setRules(request.rules());
        if (requestedMethods != null) {
            trip.getAcceptedPaymentMethods().clear();
            trip.getAcceptedPaymentMethods().addAll(requestedMethods);
        }

        return tripMapper.toResponse(tripRepository.save(trip));
    }

    /** Vrai si la demande change la date, l'heure, un lieu, le prix ou les moyens de paiement du trajet. */
    private static boolean changesBookedConditions(Trip trip, UpdateTripRequest r, Set<PaymentMethod> methods) {
        return differs(r.departureAddress(), trip.getDepartureAddress())
                || differs(r.destinationAddress(), trip.getDestinationAddress())
                || differs(r.meetingPoint(), trip.getMeetingPoint())
                || (r.departureDate() != null && !r.departureDate().equals(trip.getDepartureDate()))
                || (r.departureTime() != null && !r.departureTime().equals(trip.getDepartureTime()))
                || (r.pricePerSeat() != null && (trip.getPricePerSeat() == null
                        || r.pricePerSeat().compareTo(trip.getPricePerSeat()) != 0))
                || (methods != null && !methods.equals(trip.getAcceptedPaymentMethods()));
    }

    private static boolean differs(String requested, String current) {
        if (requested == null) return false;
        return !requested.trim().equals(current == null ? "" : current.trim());
    }

    /**
     * Moyens de paiement choisis par le conducteur : espèces, Wave ou Orange Money, au moins un.
     * Espèces : le passager paie en espèces. Wave ou Orange Money : le passager choisit entre les deux.
     * Absent (anciennes applications) : Wave et Orange Money, comme avant cette option.
     */
    private static Set<PaymentMethod> resolveAcceptedMethods(List<PaymentMethod> requested) {
        if (requested == null) {
            return new LinkedHashSet<>(MOBILE_MONEY_METHODS);
        }
        if (requested.isEmpty()) {
            throw new BadRequestException("Choisissez au moins un moyen de paiement : espèces, Wave ou Orange Money");
        }
        for (PaymentMethod method : requested) {
            if (method == null || !method.isDriverChoice()) {
                throw new BadRequestException("Moyen de paiement non autorisé pour un trajet : " + method
                        + " (choisissez parmi espèces, Wave et Orange Money)");
            }
        }
        Set<PaymentMethod> methods = new LinkedHashSet<>(requested);
        if (methods.stream().anyMatch(MOBILE_MONEY_METHODS::contains)) {
            methods.addAll(MOBILE_MONEY_METHODS);
        }
        return methods;
    }

    @Override
    @Transactional(readOnly = true)
    public TripResponse getById(UUID tripId) {
        return tripMapper.toResponse(getEntityById(tripId));
    }

    @Override
    public Trip getEntityById(UUID tripId) {
        return tripRepository.findById(tripId)
                .orElseThrow(() -> ResourceNotFoundException.of("Trip", tripId));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<TripResponse> search(TripSearchRequest criteria, Pageable pageable) {
        var spec = TripSpecifications.search(
                criteria.departureCity(), criteria.destinationCity(), criteria.departureDate(),
                criteria.minPrice(), criteria.maxPrice(), criteria.minAvailableSeats(), criteria.driver(),
                Boolean.TRUE.equals(criteria.bothWays()));
        return tripRepository.findAll(spec, pageable).map(tripMapper::toResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<TripResponse> listMine(UUID driverUserId, Pageable pageable) {
        DriverProfile driver = driverService.getOrCreateForUser(driverUserId);
        return tripRepository.findByDriverId(driver.getId(), pageable).map(tripMapper::toResponse);
    }

    @Override
    @Transactional
    public TripResponse publish(UUID driverUserId, UUID tripId) {
        Trip trip = getOwnedEntity(tripId, driverUserId);
        DriverProfile driver = trip.getDriver();

        // Règle §48-1, centralisée et configurable (app.business.driver-verification-required-to-publish).
        if (businessRuleProperties.driverVerificationRequiredToPublish()
                && driver.getVerificationStatus() != DriverVerificationStatus.VERIFIED) {
            throw new BusinessException(ErrorCode.DRIVER_NOT_VERIFIED,
                    "Le conducteur doit être vérifié avant de publier un trajet");
        }
        if (DateUtils.isPast(trip.getDepartureDate(), trip.getDepartureTime())) {
            throw new BusinessException(ErrorCode.TRIP_NOT_PUBLISHABLE, "La date de départ est déjà passée");
        }
        if (trip.getStatus() != TripStatus.DRAFT) {
            throw new BusinessException(ErrorCode.TRIP_NOT_PUBLISHABLE,
                    "Seul un trajet en brouillon peut être publié");
        }

        trip.setStatus(TripStatus.PUBLISHED);
        trip.setPublishedAt(Instant.now());
        return tripMapper.toResponse(tripRepository.save(trip));
    }

    @Override
    @Transactional
    public TripResponse cancel(UUID driverUserId, UUID tripId, String reason) {
        Trip trip = getOwnedEntity(tripId, driverUserId);
        if (trip.getStatus() == TripStatus.COMPLETED || trip.getStatus() == TripStatus.CANCELLED) {
            throw new BusinessException(ErrorCode.TRIP_NOT_PUBLISHABLE,
                    "Ce trajet ne peut plus être annulé dans son état actuel");
        }
        trip.setStatus(TripStatus.CANCELLED);
        Trip saved = tripRepository.save(trip);
        // Les passagers ayant réservé sont prévenus et remboursés intégralement (trajet + frais).
        bookingService.cancelAllForTrip(tripId,
                reason == null || reason.isBlank() ? "Trajet annulé par le conducteur" : reason);
        return tripMapper.toResponse(saved);
    }

    @Override
    @Transactional
    public TripResponse complete(UUID driverUserId, UUID tripId) {
        Trip trip = getOwnedEntity(tripId, driverUserId);
        // EXPIRED est accepté : le job d'expiration marque ainsi les trajets passés non clôturés.
        boolean completable = trip.getStatus() == TripStatus.PUBLISHED
                || trip.getStatus() == TripStatus.FULL
                || trip.getStatus() == TripStatus.EXPIRED;
        if (!completable) {
            throw new BadRequestException("Ce trajet ne peut pas être terminé dans son état actuel");
        }
        if (!DateUtils.isPast(trip.getDepartureDate(), trip.getDepartureTime())) {
            throw new BadRequestException("Le trajet ne peut être terminé qu'après l'heure de départ");
        }
        trip.setStatus(TripStatus.COMPLETED);

        List<Booking> confirmed = bookingRepository.findActivePassengersByTripId(tripId, EnumSet.of(BookingStatus.CONFIRMED));
        confirmed.forEach(booking -> booking.setStatus(BookingStatus.COMPLETED));
        bookingRepository.saveAll(confirmed);

        return tripMapper.toResponse(tripRepository.save(trip));
    }

    @Override
    @Transactional(readOnly = true)
    public List<TripPassengerResponse> listPassengers(UUID tripId, UUID requestingUserId, boolean staffView) {
        Trip trip = getEntityById(tripId);

        // Un conducteur ne peut consulter que les passagers de ses propres trajets.
        // ADMIN/CUSTOMER_SERVICE ont une vue globale, accordée par le contrôleur.
        if (!staffView && !trip.getDriver().getUser().getId().equals(requestingUserId)) {
            throw new ForbiddenException("Ce trajet n'appartient pas à ce conducteur");
        }

        var activeStatuses = EnumSet.of(
                BookingStatus.PENDING,
                BookingStatus.CONFIRMED,
                BookingStatus.COMPLETED
        );

        return bookingRepository.findActivePassengersByTripId(tripId, activeStatuses)
                .stream()
                .map(booking -> new TripPassengerResponse(
                        booking.getId(),
                        booking.getPassenger().getId(),
                        booking.getPassenger().getFirstName(),
                        booking.getPassenger().getLastName(),
                        // Le conducteur ne voit le téléphone du passager qu'une fois la réservation confirmée.
                        staffView || booking.getStatus() == BookingStatus.CONFIRMED || booking.getStatus() == BookingStatus.COMPLETED
                                ? booking.getPassenger().getPhone() : null,
                        booking.getNumberOfSeats(),
                        booking.getStatus()
                ))
                .toList();
    }

    @Override
    @Transactional
    @Scheduled(cron = "0 */15 * * * *")
    public int expireOverdueTrips() {
        List<Trip> candidates = tripRepository.findByStatusIn(List.of(TripStatus.PUBLISHED, TripStatus.FULL));
        int expired = 0;
        for (Trip trip : candidates) {
            if (DateUtils.isPast(trip.getDepartureDate(), trip.getDepartureTime())) {
                trip.setStatus(TripStatus.EXPIRED);
                tripRepository.save(trip);
                expired++;
            }
        }
        if (expired > 0) {
            log.info("TRIP_EXPIRATION_JOB expiredCount={}", expired);
        }
        return expired;
    }

    private Trip getOwnedEntity(UUID tripId, UUID driverUserId) {
        Trip trip = getEntityById(tripId);
        DriverProfile driver = driverService.getOrCreateForUser(driverUserId);
        if (!trip.getDriver().getId().equals(driver.getId())) {
            throw new ForbiddenException("Ce trajet n'appartient pas à ce conducteur");
        }
        return trip;
    }
}
