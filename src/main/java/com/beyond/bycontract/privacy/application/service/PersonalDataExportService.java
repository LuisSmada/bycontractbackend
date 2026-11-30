package com.beyond.bycontract.privacy.application.service;

import com.beyond.bycontract.privacy.domain.model.PrivacyAuditAction;
import com.beyond.bycontract.privacy.domain.repository.PersonalDataExporter;
import com.beyond.bycontract.privacy.domain.repository.PrivacyAuditLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PersonalDataExportService {

	private static final int SCHEMA_VERSION = 1;

	private final PersonalDataExporter exporter;
	private final PrivacyAuditLogRepository auditLog;
	private final Clock clock;

	@Transactional
	public Map<String, Object> export(UUID idUser) {
		Map<String, Object> data = exporter.export(idUser);
		auditLog.record(idUser, PrivacyAuditAction.DATA_EXPORTED);

		Map<String, Object> result = new LinkedHashMap<>();
		result.put("schemaVersion", SCHEMA_VERSION);
		result.put("exportedAt", LocalDateTime.now(clock).toString());
		result.putAll(data);
		return result;
	}
}
