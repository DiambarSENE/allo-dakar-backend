package sn.diafoune.allo_dakar.repositories;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;
import sn.diafoune.allo_dakar.entities.Trip;
import sn.diafoune.allo_dakar.entities.enums.TripStatus;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Critères de recherche pour GET /api/v1/trips/search. Ne retourne jamais les trajets
 * CANCELLED/EXPIRED/DRAFT, et n'expose que ceux réellement disponibles (places > 0 par défaut).
 */
public final class TripSpecifications {

    private TripSpecifications() {
    }

    /** Minuscules, sans accents ni espaces superflus : « Thiès » et « thies » donnent « thies ». */
    static String normalizeCity(String value) {
        String decomposed = Normalizer.normalize(value.trim(), Normalizer.Form.NFD);
        return decomposed.replaceAll("\\p{M}", "").toLowerCase();
    }

    /**
     * Correspondance de ville insensible à la casse et aux accents, partielle (contient).
     * Utilise l'extension PostgreSQL unaccent (migration V26).
     */
    private static Predicate cityMatches(CriteriaBuilder cb, Expression<String> column, String term) {
        String escaped = normalizeCity(term).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        Expression<String> normalizedColumn = cb.lower(cb.function("unaccent", String.class, column));
        return cb.like(normalizedColumn, "%" + escaped + "%", '\\');
    }

    public static Specification<Trip> search(
            String departureCity,
            String destinationCity,
            LocalDate departureDate,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            Integer minAvailableSeats,
            UUID driverId
    ) {
        return search(departureCity, destinationCity, departureDate, minPrice, maxPrice, minAvailableSeats, driverId, false);
    }

    /**
     * @param bothWays si vrai et que les deux villes sont renseignées, la recherche couvre aussi le
     *                 sens inverse (A→B ou B→A) : utile pour les trajets « populaires » réversibles.
     */
    public static Specification<Trip> search(
            String departureCity,
            String destinationCity,
            LocalDate departureDate,
            BigDecimal minPrice,
            BigDecimal maxPrice,
            Integer minAvailableSeats,
            UUID driverId,
            boolean bothWays
    ) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            predicates.add(root.get("status").in(TripStatus.PUBLISHED, TripStatus.FULL));

            boolean hasDeparture = departureCity != null && !departureCity.isBlank();
            boolean hasDestination = destinationCity != null && !destinationCity.isBlank();
            if (bothWays && hasDeparture && hasDestination) {
                predicates.add(cb.or(
                        cb.and(cityMatches(cb, root.get("departureCity"), departureCity),
                                cityMatches(cb, root.get("destinationCity"), destinationCity)),
                        cb.and(cityMatches(cb, root.get("departureCity"), destinationCity),
                                cityMatches(cb, root.get("destinationCity"), departureCity))));
            } else {
                if (hasDeparture) {
                    predicates.add(cityMatches(cb, root.get("departureCity"), departureCity));
                }
                if (hasDestination) {
                    predicates.add(cityMatches(cb, root.get("destinationCity"), destinationCity));
                }
            }
            if (departureDate != null) {
                predicates.add(cb.equal(root.get("departureDate"), departureDate));
            }
            if (minPrice != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("pricePerSeat"), minPrice));
            }
            if (maxPrice != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("pricePerSeat"), maxPrice));
            }
            int seatsThreshold = (minAvailableSeats == null || minAvailableSeats < 1) ? 1 : minAvailableSeats;
            predicates.add(cb.greaterThanOrEqualTo(root.get("availableSeats"), seatsThreshold));

            if (driverId != null) {
                // driverId ici est l'ID du compte utilisateur (User), pas celui du DriverProfile —
                // cohérent avec TripResponse.driverId (voir TripMapper) : la convention dans tout
                // le reste de l'API est que tout "driverId"/"driverUserId" exposé à l'extérieur
                // identifie l'utilisateur, jamais le profil interne.
                predicates.add(cb.equal(root.get("driver").get("user").get("id"), driverId));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}
