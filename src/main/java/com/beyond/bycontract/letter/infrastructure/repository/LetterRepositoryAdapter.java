package com.beyond.bycontract.letter.infrastructure.repository;

import com.beyond.bycontract.letter.domain.model.Letter;
import com.beyond.bycontract.letter.domain.repository.LetterRepository;
import com.beyond.bycontract.letter.infrastructure.entity.LetterEntity;
import com.beyond.bycontract.shared.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class LetterRepositoryAdapter implements LetterRepository {

	private final JpaLetterRepository jpaRepository;

	@Override
	public Letter save(Letter letter) {
		LetterEntity entity = letter.getId() == null
				? new LetterEntity()
				: jpaRepository.findById(letter.getId()).orElseThrow(() -> new ResourceNotFoundException("Lettre introuvable : " + letter.getId()));

		entity.setContractId(letter.getContractId());
		entity.setDeadlineId(letter.getDeadlineId());
		entity.setOwnerId(letter.getOwnerId());
		entity.setKind(letter.getKind());
		entity.setTitle(letter.getTitle());
		entity.setBody(letter.getBody());
		entity.setPlainText(letter.getPlainText());
		entity.setLetterDate(letter.getLetterDate());
		entity.setNoticeDeadline(letter.getNoticeDeadline());
		entity.setEndDate(letter.getEndDate());
		entity.setStatus(letter.getStatus());
		entity.setSignedPdfKey(letter.getSignedPdfKey());
		entity.setSentAt(letter.getSentAt());
		entity.setSentMethod(letter.getSentMethod());
		entity.setCreatedAt(letter.getCreatedAt());
		entity.setModifiedAt(letter.getModifiedAt());

		return toDomain(jpaRepository.save(entity));
	}

	@Override
	public Optional<Letter> findById(UUID id) {
		return jpaRepository.findById(id).map(this::toDomain);
	}

	@Override
	public List<Letter> findByContractId(UUID contractId) {
		return jpaRepository.findByContractIdOrderByCreatedAtDesc(contractId).stream().map(this::toDomain).toList();
	}

	@Override
	public void deleteById(UUID id) {
		jpaRepository.deleteById(id);
	}

	@Override
	public void deleteByContractId(UUID contractId) {
		jpaRepository.deleteByContractId(contractId);
	}

	@Override
	public Map<UUID, Letter> findLatestByDeadlineIds(Collection<UUID> deadlineIds) {
		if (deadlineIds.isEmpty()) {
			return Map.of();
		}
		Map<UUID, Letter> latest = new HashMap<>();
		// Plus récentes d'abord : la première rencontrée pour une échéance est la dernière créée
		for (LetterEntity entity : jpaRepository.findByDeadlineIdInOrderByCreatedAtDesc(deadlineIds)) {
			latest.putIfAbsent(entity.getDeadlineId(), toDomain(entity));
		}
		return latest;
	}

	@Override
	public void detachFromDeadline(UUID deadlineId) {
		jpaRepository.detachFromDeadline(deadlineId);
	}

	private Letter toDomain(LetterEntity entity) {
		return new Letter(
				entity.getId(),
				entity.getContractId(),
				entity.getDeadlineId(),
				entity.getOwnerId(),
				entity.getKind(),
				entity.getTitle(),
				entity.getBody(),
				entity.getPlainText(),
				entity.getLetterDate(),
				entity.getNoticeDeadline(),
				entity.getEndDate(),
				entity.getStatus(),
				entity.getSignedPdfKey(),
				entity.getSentAt(),
				entity.getSentMethod(),
				entity.getCreatedAt(),
				entity.getModifiedAt()
		);
	}
}
