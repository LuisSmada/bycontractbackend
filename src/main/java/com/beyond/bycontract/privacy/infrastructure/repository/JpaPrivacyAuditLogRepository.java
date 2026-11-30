package com.beyond.bycontract.privacy.infrastructure.repository;

import com.beyond.bycontract.privacy.infrastructure.entity.PrivacyAuditLogEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface JpaPrivacyAuditLogRepository extends JpaRepository<PrivacyAuditLogEntity, UUID> {
}
