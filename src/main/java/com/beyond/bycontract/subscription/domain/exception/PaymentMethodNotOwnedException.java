package com.beyond.bycontract.subscription.domain.exception;

import org.springframework.security.access.AccessDeniedException;

/**
 * La carte appartient à un autre client Stripe. Mappée en HTTP 403 avec le code PAYMENT_METHOD_NOT_OWNED,
 * pour que le front la distingue d'une session absente (403 sans corps).
 */
public class PaymentMethodNotOwnedException extends AccessDeniedException {
    public PaymentMethodNotOwnedException(String message) {
        super(message);
    }
}
