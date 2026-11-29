package com.beyond.bycontract.subscription.domain.exception;

/**
 * Le compte est en lecture seule (abonnement annulé, impayé ou essai terminé). Mappée en HTTP 402.
 */
public class SubscriptionRequiredException extends RuntimeException {
	public SubscriptionRequiredException(String message) {
		super(message);
	}
}
