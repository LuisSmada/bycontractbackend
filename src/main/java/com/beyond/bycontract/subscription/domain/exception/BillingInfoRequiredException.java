package com.beyond.bycontract.subscription.domain.exception;

/** L'utilisateur doit renseigner son nom et son adresse de facturation avant de s'abonner. Mappée en HTTP 400. */
public class BillingInfoRequiredException extends RuntimeException {
    public BillingInfoRequiredException(String message) {
        super(message);
    }
}
