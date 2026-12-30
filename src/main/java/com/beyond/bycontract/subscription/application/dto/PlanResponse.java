package com.beyond.bycontract.subscription.application.dto;

import java.math.BigDecimal;

/** Offre d'abonnement affichée dans l'application. amount est hors taxes, en unités (19.90) ; interval vaut month ou year. */
public record PlanResponse(
        String priceId,
        String name,
        BigDecimal amount,
        String currency,
        String interval,
        String description
) {
}
