package com.beyond.bycontract.support.presentation;

/** Corps de POST /support/messages. La catégorie reste une chaîne : une valeur inconnue reçoit un message d'erreur clair. */
public record SupportMessageRequest(String category, String message, String pagePath) {
}
