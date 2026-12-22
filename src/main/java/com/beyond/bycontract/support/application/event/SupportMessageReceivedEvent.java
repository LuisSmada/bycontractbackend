package com.beyond.bycontract.support.application.event;

import java.util.UUID;

/** Publié quand un message est enregistré : l'e-mail part une fois la transaction validée. */
public record SupportMessageReceivedEvent(UUID messageId) {
}
