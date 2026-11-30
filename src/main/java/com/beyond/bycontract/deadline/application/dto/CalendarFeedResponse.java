package com.beyond.bycontract.deadline.application.dto;

/**
 * url et webcalUrl ne sont renseignés qu'à la création du flux (le jeton n'est pas récupérable ensuite).
 * webcalUrl ouvre directement l'application de calendrier installée.
 */
public record CalendarFeedResponse(boolean enabled, String url, String webcalUrl) {
}
