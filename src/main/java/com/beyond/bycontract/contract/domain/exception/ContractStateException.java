package com.beyond.bycontract.contract.domain.exception;

/**
 * Opération impossible dans l'état actuel du contrat (verrouillé, mauvais statut...). Mappée en HTTP 409.
 */
public class ContractStateException extends RuntimeException {
	public ContractStateException(String message) {
		super(message);
	}
}
