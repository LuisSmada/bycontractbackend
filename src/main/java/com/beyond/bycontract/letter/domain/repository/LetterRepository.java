package com.beyond.bycontract.letter.domain.repository;

import com.beyond.bycontract.letter.domain.model.Letter;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.Collection;
import java.util.Map;

public interface LetterRepository {

	Letter save(Letter letter);

	Optional<Letter> findById(UUID id);

	// Plus récentes d'abord
	List<Letter> findByContractId(UUID contractId);

	void deleteById(UUID id);

	void deleteByContractId(UUID contractId);

	// La dernière lettre créée pour chacune de ces échéances ; les échéances sans lettre sont absentes
	Map<UUID, Letter> findLatestByDeadlineIds(Collection<UUID> deadlineIds);

	// Une échéance supprimée ne laisse pas de lien orphelin
	void detachFromDeadline(UUID deadlineId);
}
