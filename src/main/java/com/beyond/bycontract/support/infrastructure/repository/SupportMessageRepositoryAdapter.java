package com.beyond.bycontract.support.infrastructure.repository;

import com.beyond.bycontract.support.domain.model.SupportCategory;
import com.beyond.bycontract.support.domain.model.SupportMessage;
import com.beyond.bycontract.support.domain.repository.SupportMessageRepository;
import com.beyond.bycontract.support.infrastructure.entity.SupportMessageEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class SupportMessageRepositoryAdapter implements SupportMessageRepository {

	private final JpaSupportMessageRepository jpaRepository;

	@Override
	public SupportMessage save(SupportMessage message) {
		SupportMessageEntity entity = message.getId() == null
				? new SupportMessageEntity()
				: jpaRepository.findById(message.getId()).orElseGet(SupportMessageEntity::new);

		entity.setUserId(message.getUserId());
		entity.setCategory(message.getCategory());
		entity.setMessage(message.getMessage());
		entity.setPagePath(message.getPagePath());
		entity.setStatus(message.getStatus());
		entity.setEmailAttempts(message.getAttempts());
		entity.setNextAttemptAt(message.getNextAttemptAt());
		entity.setCreatedAt(message.getCreatedAt());
		entity.setEmailedAt(message.getEmailedAt());
		return toDomain(jpaRepository.save(entity));
	}

	@Override
	public Optional<SupportMessage> findByIdForUpdate(UUID id) {
		return jpaRepository.findByIdForUpdate(id).map(this::toDomain);
	}

	@Override
	public Optional<SupportMessage> findDuplicate(UUID userId, SupportCategory category, String message, LocalDateTime since) {
		return jpaRepository.findFirstByUserIdAndCategoryAndMessageAndCreatedAtAfterOrderByCreatedAtDesc(userId, category, message, since)
				.map(this::toDomain);
	}

	@Override
	public List<LocalDateTime> findCreatedAtSince(UUID userId, LocalDateTime since) {
		return jpaRepository.findCreatedAtSince(userId, since);
	}

	@Override
	public List<UUID> findDueIds(LocalDateTime now, int limit) {
		return jpaRepository.findDueIds(now, PageRequest.of(0, limit));
	}

	@Override
	public long countExhausted() {
		return jpaRepository.countExhausted();
	}

	private SupportMessage toDomain(SupportMessageEntity e) {
		return new SupportMessage(e.getId(), e.getUserId(), e.getCategory(), e.getMessage(), e.getPagePath(), e.getStatus(),
				e.getEmailAttempts(), e.getNextAttemptAt(), e.getCreatedAt(), e.getEmailedAt());
	}
}
