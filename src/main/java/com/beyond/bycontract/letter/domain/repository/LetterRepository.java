package com.beyond.bycontract.letter.domain.repository;

import com.beyond.bycontract.letter.domain.model.Letter;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LetterRepository {

	Letter save(Letter letter);

	Optional<Letter> findById(UUID id);

	// Plus récentes d'abord
	List<Letter> findByContractId(UUID contractId);

	void deleteById(UUID id);

	void deleteByContractId(UUID contractId);
}
