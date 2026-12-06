package com.beyond.bycontract.deadline.domain.repository;

import com.beyond.bycontract.deadline.domain.model.DeadlineEvent;

import java.util.List;
import java.util.UUID;

public interface DeadlineEventRepository {

	DeadlineEvent save(DeadlineEvent event);

	// Du plus ancien au plus récent
	List<DeadlineEvent> findByDeadlineId(UUID deadlineId);

	// Le plus récent, pour garantir un ordre strict des événements d'une même échéance
	java.util.Optional<DeadlineEvent> findLastByDeadlineId(UUID deadlineId);
}
