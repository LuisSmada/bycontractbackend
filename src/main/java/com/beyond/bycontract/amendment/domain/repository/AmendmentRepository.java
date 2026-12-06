package com.beyond.bycontract.amendment.domain.repository;

import com.beyond.bycontract.amendment.domain.model.Amendment;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface AmendmentRepository {

	Amendment save(Amendment amendment);

	Optional<Amendment> findById(UUID id);

	// Plus récents d'abord
	List<Amendment> findByContractId(UUID contractId);

	// Au plus un avenant non appliqué par contrat
	Optional<Amendment> findOpenByContractId(UUID contractId);

	int nextNumber(UUID contractId);

	long countAppliedByContractId(UUID contractId);

	// Pour les listes : une seule requête pour tous les contrats
	Map<UUID, Long> countAppliedByContractIds(Collection<UUID> contractIds);

	// contrat -> avenant en cours ; les contrats sans avenant en cours sont absents
	Map<UUID, UUID> findOpenIdsByContractIds(Collection<UUID> contractIds);

	// Avenants signés dont la date d'effet est atteinte
	List<Amendment> findDue(LocalDate today);

	// Avenants de l'utilisateur appliqués entre from (inclus) et to (exclu)
	List<Amendment> findAppliedBetween(UUID ownerId, java.time.LocalDateTime from, java.time.LocalDateTime to);

	void deleteById(UUID id);

	void deleteByContractId(UUID contractId);

	// Le dernier avenant créé pour chacune de ces échéances ; les échéances sans avenant sont absentes
	Map<UUID, Amendment> findLatestByDeadlineIds(Collection<UUID> deadlineIds);

	// Une échéance supprimée ne laisse pas de lien orphelin
	void detachFromDeadline(UUID deadlineId);
}
