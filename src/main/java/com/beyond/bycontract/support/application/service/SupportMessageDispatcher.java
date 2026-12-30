package com.beyond.bycontract.support.application.service;

import com.beyond.bycontract.email.domain.model.SupportConfirmation;
import com.beyond.bycontract.email.domain.model.SupportEmail;
import com.beyond.bycontract.email.domain.repository.EmailRepository;
import com.beyond.bycontract.support.domain.model.SupportMessage;
import com.beyond.bycontract.support.domain.repository.SupportMessageRepository;
import com.beyond.bycontract.user.domain.model.User;
import com.beyond.bycontract.user.domain.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * Livre les messages au support par e-mail : tout de suite après l'enregistrement, puis en reprise (3 essais au total,
 * avec un délai croissant) si le service d'envoi est en panne. Un message n'est jamais perdu : il reste en base.
 */
@Service
@Slf4j
public class SupportMessageDispatcher {

	private static final int BATCH_SIZE = 50;

	private final SupportMessageRepository repository;
	private final UserRepository userRepository;
	private final EmailRepository emailRepository;
	private final Clock clock;
	private final String supportEmail;
	private final TransactionTemplate transaction;

	public SupportMessageDispatcher(
			SupportMessageRepository repository,
			UserRepository userRepository,
			EmailRepository emailRepository,
			Clock clock,
			@Value("${app.support.email}") String supportEmail,
			PlatformTransactionManager transactionManager
	) {
		this.repository = repository;
		this.userRepository = userRepository;
		this.emailRepository = emailRepository;
		this.clock = clock;
		this.supportEmail = supportEmail;
		this.transaction = new TransactionTemplate(transactionManager);
	}

	/** Envoie un message. Ne lève jamais d'exception : un échec est enregistré et le message sera retenté. @return true si le message est parti */
	public boolean dispatch(UUID messageId) {
		try {
			return Boolean.TRUE.equals(transaction.execute(status -> deliver(messageId)));
		} catch (RuntimeException e) {
			log.error("Livraison du message support {} impossible", messageId, e);
			return false;
		}
	}

	/** Reprend les messages dont la prochaine tentative est échue. @return le nombre de messages livrés */
	public int dispatchDue(LocalDateTime now) {
		List<UUID> due = transaction.execute(status -> repository.findDueIds(now, BATCH_SIZE));
		int delivered = 0;
		for (UUID id : due == null ? List.<UUID>of() : due) {
			if (dispatch(id)) {
				delivered++;
			}
		}

		Long exhausted = transaction.execute(status -> repository.countExhausted());
		if (exhausted != null && exhausted > 0) {
			log.error("{} message(s) au support non livré(s) après {} essais : à traiter à la main (statut EMAIL_FAILED)", exhausted, SupportMessage.MAX_ATTEMPTS);
		}
		return delivered;
	}

	private boolean deliver(UUID messageId) {
		SupportMessage message = repository.findByIdForUpdate(messageId).orElse(null);
		if (message == null || message.isEmailed()) {
			return false;
		}
		User user = userRepository.getUserById(message.getUserId()).orElse(null);
		if (user == null) {
			// Compte supprimé entre-temps : ses messages sont supprimés avec lui
			return false;
		}

		LocalDateTime now = LocalDateTime.now(clock);
		boolean delivered = false;
		try {
			emailRepository.sendSupportMessageEmail(new SupportEmail(
					supportEmail,
					user.getEmail(),
					message.getCategory().label(),
					message.getMessage(),
					message.getId(),
					user.getId(),
					user.getFirstName() + " " + user.getLastName(),
					message.getPagePath(),
					user.getStripeSubscriptionStatus(),
					message.getCreatedAt()));
			message.markEmailed(now);
			delivered = true;
		} catch (RuntimeException e) {
			message.markEmailFailed(now);
			log.error("Envoi du message support {} échoué (essai {}/{}, statut {})", message.getId(), message.getAttempts(), SupportMessage.MAX_ATTEMPTS, message.getStatus(), e);
		}
		repository.save(message);
		if (delivered) {
			confirmToUser(user, message);
		}
		return delivered;
	}

	// Accusé de réception : un échec est sans conséquence, le message est déjà chez le support et ne doit pas être renvoyé
	private void confirmToUser(User user, SupportMessage message) {
		try {
			emailRepository.sendSupportConfirmationEmail(new SupportConfirmation(
					user.getEmail(),
					user.getFirstName(),
					message.getCategory().label(),
					message.getMessage(),
					message.getId(),
					message.getCreatedAt()));
		} catch (RuntimeException e) {
			log.warn("Accusé de réception du message support {} non envoyé", message.getId(), e);
		}
	}
}
