package com.beyond.bycontract.subscription.application.dto;

import java.time.LocalDateTime;

/** Même contenu que GET /subscriptions/status, plus paymentClientSecret : non nul seulement si la banque exige le 3D Secure. */
public record SubscriptionCreatedResponse(
        String status,
        LocalDateTime trialEndDate,
        String cardBrand,
        String cardLast4,
        String planName,
        Double planPrice,
        LocalDateTime currentPeriodEnd,
        boolean readOnly,
        String paymentClientSecret
) {
    public static SubscriptionCreatedResponse of(SubscriptionStatusResponse status, String paymentClientSecret) {
        return new SubscriptionCreatedResponse(status.status(), status.trialEndDate(), status.cardBrand(), status.cardLast4(), status.planName(),
                status.planPrice(), status.currentPeriodEnd(), status.readOnly(), paymentClientSecret);
    }
}
