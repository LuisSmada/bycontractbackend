package com.beyond.bycontract.subscription.application.dto;

import java.math.BigDecimal;

/**
 * Offre d'abonnement affichée dans l'application. amount est hors taxes, en unités (19.90).
 * interval vaut month ou year ; une offre de test configurée peut aussi valoir day ou week. intervalCount : nombre d'intervalles
 * entre deux prélèvements (1 pour un abonnement mensuel, 2 avec interval day pour « tous les 2 jours »).
 */
public record PlanResponse(
        String priceId,
        String name,
        BigDecimal amount,
        String currency,
        String interval,
        long intervalCount,
        String description
) {
}
