package com.beyond.bycontract.contract.domain.model;

import java.util.EnumSet;
import java.util.Set;

public enum ContractStatus {
	DRAFT,
	IN_REVIEW,
	AWAITING_SIGNATURE,
	SIGNED,
	ACTIVE,
	EXPIRED,
	TERMINATED;

	// Statuts que le client peut poser via POST/PATCH /contracts
	private static final Set<ContractStatus> USER_SETTABLE = EnumSet.of(DRAFT, IN_REVIEW, AWAITING_SIGNATURE);

	// Une fois signé, le contrat (et ses états suivants) ne peut plus être modifié
	private static final Set<ContractStatus> LOCKED = EnumSet.of(SIGNED, ACTIVE, EXPIRED, TERMINATED);

	public boolean isLocked() {
		return LOCKED.contains(this);
	}

	public boolean isUserSettable() {
		return USER_SETTABLE.contains(this);
	}

	/**
	 * DRAFT, IN_REVIEW et AWAITING_SIGNATURE peuvent librement passer de l'un à l'autre.
	 * Les autres statuts sont posés uniquement par le serveur.
	 */
	public boolean canBeChangedByUserTo(ContractStatus target) {
		return this.isUserSettable() && target.isUserSettable();
	}
}
