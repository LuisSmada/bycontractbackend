package com.beyond.bycontract.notification.infrastructure.repository;

import com.beyond.bycontract.notification.domain.repository.ReminderLogRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public class ReminderLogRepositoryAdapter implements ReminderLogRepository {

	@PersistenceContext
	private EntityManager em;

	// La clé primaire (deadline_id, kind) rend l'enregistrement atomique : ON CONFLICT DO NOTHING ne retourne 0 que pour un doublon
	@Override
	public boolean tryRegister(UUID deadlineId, String kind) {
		int inserted = em.createNativeQuery("INSERT INTO deadline_reminder_log (deadline_id, kind) VALUES (:deadline, :kind) ON CONFLICT DO NOTHING")
				.setParameter("deadline", deadlineId)
				.setParameter("kind", kind)
				.executeUpdate();
		return inserted > 0;
	}

	@Override
	public void unregister(UUID deadlineId, String kind) {
		em.createNativeQuery("DELETE FROM deadline_reminder_log WHERE deadline_id = :deadline AND kind = :kind")
				.setParameter("deadline", deadlineId)
				.setParameter("kind", kind)
				.executeUpdate();
	}
}
