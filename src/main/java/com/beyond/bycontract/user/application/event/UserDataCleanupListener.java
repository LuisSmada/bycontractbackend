package com.beyond.bycontract.user.application.event;

import com.beyond.bycontract.shared.infrastructure.S3StorageService;
import com.beyond.bycontract.signature.application.port.SignatureGateway;
import com.beyond.bycontract.subscription.application.port.PaymentGateway;
import com.beyond.bycontract.user.domain.event.UserDeletedEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.UUID;

/**
 * Supprime les fichiers S3 d'un utilisateur supprimé et archive ses demandes de signature, une fois la suppression en base validée.
 * Une erreur ici n'annule pas la suppression du compte : elle est loguée avec le dossier concerné pour un nettoyage manuel.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class UserDataCleanupListener {

	private final S3StorageService storageService;
	private final SignatureGateway signatureGateway;
	private final PaymentGateway paymentGateway;

	@TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
	public void onUserDeleted(UserDeletedEvent event) {
		deletePrefix("media/" + event.idUser() + "/");

		for (UUID idContract : event.contractIds()) {
			deletePrefix("contracts/" + idContract + "/");
		}

		for (String externalId : event.signatureExternalIds()) {
			try {
				signatureGateway.cancelSubmission(externalId);
			} catch (RuntimeException e) {
				log.error("Demande de signature {} de l'utilisateur supprimé {} non archivée chez DocuSeal", externalId, event.idUser(), e);
			}
		}

		// L'abonnement est déjà résilié (avant la suppression) ; on supprime le client Stripe et ses cartes enregistrées
		if (event.stripeIdCustomer() != null && !event.stripeIdCustomer().isBlank()) {
			try {
				paymentGateway.deleteCustomer(event.stripeIdCustomer());
			} catch (RuntimeException e) {
				log.error("Client Stripe {} de l'utilisateur supprimé {} non supprimé : à supprimer manuellement", event.stripeIdCustomer(), event.idUser(), e);
			}
		}
	}

	private void deletePrefix(String prefix) {
		try {
			int deleted = storageService.deletePrefix(prefix);
			log.info("S3 : {} objet(s) supprimé(s) sous {}", deleted, prefix);
		} catch (RuntimeException e) {
			log.error("S3 : suppression de {} échouée, objets orphelins à nettoyer manuellement", prefix, e);
		}
	}
}
