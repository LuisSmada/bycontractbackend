package com.beyond.bycontract.user.domain.repository;

import java.util.List;
import java.util.UUID;

/**
 * Supprime toutes les données rattachées à un utilisateur (contrats, parties, modèles...) pour que le compte puisse être supprimé.
 */
public interface UserDataPurger {

	/**
	 * @param contractIds         contrats supprimés : leurs fichiers S3 doivent être supprimés ensuite
	 * @param signatureExternalIds demandes de signature chez le prestataire, à archiver ensuite
	 */
	record PurgeResult(List<UUID> contractIds, List<String> signatureExternalIds) {}

	PurgeResult purge(UUID idUser, String email);
}
