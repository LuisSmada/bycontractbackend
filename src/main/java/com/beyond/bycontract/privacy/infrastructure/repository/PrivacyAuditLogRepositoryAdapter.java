package com.beyond.bycontract.privacy.infrastructure.repository;

import com.beyond.bycontract.privacy.domain.model.PrivacyAuditAction;
import com.beyond.bycontract.privacy.domain.repository.PrivacyAuditLogRepository;
import com.beyond.bycontract.privacy.infrastructure.entity.PrivacyAuditLogEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class PrivacyAuditLogRepositoryAdapter implements PrivacyAuditLogRepository {

	private final JpaPrivacyAuditLogRepository jpaRepository;
	private final Clock clock;

	@Override
	public void record(UUID userRef, PrivacyAuditAction action) {
		PrivacyAuditLogEntity entity = new PrivacyAuditLogEntity();
		entity.setUserRef(userRef);
		entity.setAction(action);
		entity.setCreatedAt(LocalDateTime.now(clock));
		jpaRepository.save(entity);
	}
}
