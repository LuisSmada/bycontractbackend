package com.beyond.bycontract.subscription.application.dto;

/**
 * Informations de facturation, en lecture comme en écriture. Les règles de validation sont dans BillingInfo,
 * pour que tous les messages d'erreur soient en français et affichables tels quels.
 * line2 vaut null quand il n'y a pas de complément d'adresse.
 */
public record FacturationInformationsResponse(
        String name,
        String email,
        String line1,
        String line2,
        String city,
        String postalCode,
        String country
) {
}
