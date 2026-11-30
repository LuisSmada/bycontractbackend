package com.beyond.bycontract.letter.infrastructure.repository;

import com.beyond.bycontract.letter.infrastructure.entity.LetterEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface JpaLetterRepository extends JpaRepository<LetterEntity, UUID> {

	List<LetterEntity> findByContractIdOrderByCreatedAtDesc(UUID contractId);

	void deleteByContractId(UUID contractId);
}
