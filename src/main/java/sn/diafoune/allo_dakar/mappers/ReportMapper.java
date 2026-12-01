package sn.diafoune.allo_dakar.mappers;

import org.springframework.stereotype.Component;
import sn.diafoune.allo_dakar.entities.Report;
import sn.diafoune.allo_dakar.entities.User;
import sn.diafoune.allo_dakar.web.dtos.report.ReportResponse;

/** Traverse des associations LAZY (reporter, reportedUser) : à appeler dans une transaction. */
@Component
public class ReportMapper {

    public ReportResponse toResponse(Report report) {
        if (report == null) {
            return null;
        }
        return new ReportResponse(
                report.getId(),
                report.getReporter().getId(),
                fullName(report.getReporter()),
                report.getReportedUser() != null ? report.getReportedUser().getId() : null,
                fullName(report.getReportedUser()),
                report.getTrip() != null ? report.getTrip().getId() : null,
                report.getBooking() != null ? report.getBooking().getId() : null,
                report.getReview() != null ? report.getReview().getId() : null,
                report.getReason(),
                report.getDescription(),
                report.getStatus(),
                report.getResolution(),
                report.getCreatedAt(),
                report.getResolvedAt()
        );
    }

    private static String fullName(User user) {
        return user == null ? null : (user.getFirstName() + " " + user.getLastName()).trim();
    }
}
