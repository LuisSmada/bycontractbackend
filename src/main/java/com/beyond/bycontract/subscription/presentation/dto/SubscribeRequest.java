package com.beyond.bycontract.subscription.presentation.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record SubscribeRequest(
        @NotBlank(message = "L'offre est requise")
        @Pattern(regexp = "^price_[A-Za-z0-9_]+$", message = "Identifiant d'offre invalide")
        String priceId,
        @NotBlank(message = "L'identifiant de la carte est requis")
        @Pattern(regexp = "^pm_[A-Za-z0-9_]+$", message = "Identifiant de carte invalide")
        String paymentMethodId
) {
}
