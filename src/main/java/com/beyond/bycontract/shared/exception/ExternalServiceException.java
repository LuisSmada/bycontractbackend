package com.beyond.bycontract.shared.exception;

// Échec d'un service tiers (Stripe, SMTP, S3). Le message est affiché à l'utilisateur, la cause est seulement loguée. Mappée en HTTP 502.
public class ExternalServiceException extends RuntimeException {
    public ExternalServiceException(String message) {
        super(message);
    }

    public ExternalServiceException(String message, Throwable cause) {
        super(message, cause);
    }
}
