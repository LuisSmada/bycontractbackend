package com.beyond.bycontract.notification.domain.repository;

import java.util.UUID;

/**
 * Journal anti-doublon : un rappel de chaque sorte au plus par échéance.
 */
public interface ReminderLogRepository {

	/**
	 * @return true si ce rappel n'avait jamais été enregistré (donc à envoyer), false s'il l'a déjà été
	 */
	boolean tryRegister(UUID deadlineId, String kind);

	/**
	 * Annule l'enregistrement d'un rappel dont l'envoi a échoué, pour qu'il soit retenté au prochain passage.
	 */
	void unregister(UUID deadlineId, String kind);
}
