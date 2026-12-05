package com.beyond.bycontract.signature.domain.repository;

import com.beyond.bycontract.signature.domain.model.SignatureRequest;
import com.beyond.bycontract.signature.domain.model.SignatureRequestStatus;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface SignatureRequestRepository {

	SignatureRequest save(SignatureRequest request);

	Optional<SignatureRequest> findPendingByContractId(UUID idContract);

	Optional<SignatureRequest> findLatestByContractId(UUID idContract);

	// Statut de la dernière demande de chaque contrat, en une seule requête ; les contrats sans demande sont absents
	Map<UUID, SignatureRequestStatus> findLatestStatusByContractIds(Collection<UUID> idContracts);

	// Verrouille la ligne : deux webhooks concurrents pour la même demande sont sérialisés
	Optional<SignatureRequest> findByExternalIdForUpdate(String externalId);

	boolean existsPendingByContractId(UUID idContract);

	Optional<SignatureRequest> findPendingByLetterId(UUID idLetter);

	Optional<SignatureRequest> findLatestByLetterId(UUID idLetter);

	boolean existsPendingByLetterId(UUID idLetter);

	void deleteByLetterId(UUID idLetter);

	Optional<SignatureRequest> findPendingByAmendmentId(UUID idAmendment);

	Optional<SignatureRequest> findLatestByAmendmentId(UUID idAmendment);

	boolean existsPendingByAmendmentId(UUID idAmendment);

	void deleteByAmendmentId(UUID idAmendment);

	// Toutes les demandes du contrat, lettres comprises
	void deleteByContractId(UUID idContract);
}
