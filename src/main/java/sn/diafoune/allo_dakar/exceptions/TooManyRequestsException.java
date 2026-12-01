package sn.diafoune.allo_dakar.exceptions;

import org.springframework.http.HttpStatus;

/** Trop de requêtes sur un endpoint public (anti-spam). Statut HTTP 429. */
public class TooManyRequestsException extends ApiException {

    public TooManyRequestsException(String message) {
        super(HttpStatus.TOO_MANY_REQUESTS, ErrorCode.TOO_MANY_REQUESTS, message);
    }
}
