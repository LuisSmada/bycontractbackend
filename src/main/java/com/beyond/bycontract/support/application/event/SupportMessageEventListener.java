package com.beyond.bycontract.support.application.event;

import com.beyond.bycontract.support.application.service.SupportMessageDispatcher;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@RequiredArgsConstructor
public class SupportMessageEventListener {

	private final SupportMessageDispatcher dispatcher;

	// Après validation de la transaction et hors du fil de la requête : la réponse 202 n'attend pas le serveur SMTP.
	// Si l'envoi n'a pas lieu (arrêt du serveur...), la tâche planifiée reprend le message.
	@Async
	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void onReceived(SupportMessageReceivedEvent event) {
		dispatcher.dispatch(event.messageId());
	}
}
