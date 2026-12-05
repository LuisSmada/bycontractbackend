package com.beyond.bycontract.deadline.domain.model;

import java.util.EnumSet;
import java.util.Set;

/** Issue d'une échéance clôturée. Null tant qu'elle est ouverte. */
public enum DeadlineOutcome {
	// Utilisateur (DONE)
	NOT_RENEWED,
	RENEGOTIATED,
	RENEWED,
	TERMINATED,
	// Système (DONE) : préavis raté, reconduction tacite
	AUTO_RENEWED,
	// Système (DISMISSED) : contrat expiré, résilié ou archivé
	CONTRACT_ENDED,
	// Utilisateur (DISMISSED) ; posée aussi par le système quand l'échéance ne correspond plus au contrat
	NOT_APPLICABLE,
	// Utilisateur (DONE ou DISMISSED)
	OTHER;

	private static final Set<DeadlineOutcome> USER_DONE = EnumSet.of(NOT_RENEWED, RENEGOTIATED, RENEWED, TERMINATED, OTHER);
	private static final Set<DeadlineOutcome> USER_DISMISSED = EnumSet.of(NOT_APPLICABLE, OTHER);

	public boolean isAllowedForUser(DeadlineStatus closedStatus) {
		return switch (closedStatus) {
			case DONE -> USER_DONE.contains(this);
			case DISMISSED -> USER_DISMISSED.contains(this);
			case OPEN -> false;
		};
	}
}
