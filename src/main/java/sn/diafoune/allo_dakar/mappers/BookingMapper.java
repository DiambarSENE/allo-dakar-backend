package sn.diafoune.allo_dakar.mappers;

import org.springframework.stereotype.Component;
import sn.diafoune.allo_dakar.entities.Booking;
import sn.diafoune.allo_dakar.web.dtos.booking.BookingResponse;
import sn.diafoune.allo_dakar.web.dtos.booking.PartyInfo;

@Component
public class BookingMapper {

    private final TripMapper tripMapper;

    public BookingMapper(TripMapper tripMapper) {
        this.tripMapper = tripMapper;
    }

    public BookingResponse toResponse(Booking booking) {
        return build(booking, false);
    }

    /** Vue équipe (admin, service client) : ajoute nom, prénom, téléphone et e-mail du passager et du conducteur. */
    public BookingResponse toStaffResponse(Booking booking) {
        return build(booking, true);
    }

    private static PartyInfo party(sn.diafoune.allo_dakar.entities.User user) {
        return new PartyInfo(user.getId(), user.getFirstName(), user.getLastName(), user.getPhone(), user.getEmail());
    }

    private BookingResponse build(Booking booking, boolean withParties) {
        if (booking == null) {
            return null;
        }
        // Confiance et sécurité : les numéros de téléphone ne sont échangés qu'une fois la réservation confirmée.
        boolean contactsShared = booking.getStatus() == sn.diafoune.allo_dakar.entities.enums.BookingStatus.CONFIRMED
                || booking.getStatus() == sn.diafoune.allo_dakar.entities.enums.BookingStatus.COMPLETED;
        return new BookingResponse(
                booking.getId(),
                booking.getBookingReference(),
                tripMapper.toSummary(booking.getTrip()),
                booking.getPassenger().getId(),
                booking.getNumberOfSeats(),
                booking.getUnitPrice(),
                booking.getReservationFee(),
                booking.getTotalAmount(),
                booking.getRefundAmount(),
                booking.getRefundedAt(),
                booking.getStatus(),
                booking.getPaymentStatus(),
                booking.getPaymentMethod(),
                booking.getBookedAt(),
                booking.getConfirmedAt(),
                booking.getCancelledAt(),
                contactsShared ? booking.getTrip().getDriver().getUser().getPhone() : null,
                contactsShared ? booking.getPassenger().getPhone() : null,
                withParties ? party(booking.getPassenger()) : null,
                withParties ? party(booking.getTrip().getDriver().getUser()) : null
        );
    }
}
