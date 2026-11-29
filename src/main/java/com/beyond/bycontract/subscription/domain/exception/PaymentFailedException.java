package com.beyond.bycontract.subscription.domain.exception;

/**
 * Le paiement a été refusé (carte refusée, authentification requise...). Mappée en HTTP 402.
 */
public class PaymentFailedException extends RuntimeException {
    public PaymentFailedException(String message) {
        super(message);
    }

    public PaymentFailedException(String message, Throwable cause) {
        super(message, cause);
    }
}
