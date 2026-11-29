package com.beyond.bycontract.subscription.presentation.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record PaymentMethodRequest(
        @NotBlank(message = "L'identifiant de la carte est requis")
        @Pattern(regexp = "^pm_[A-Za-z0-9_]+$", message = "Identifiant de carte invalide")
        String paymentMethodId
) {
}
