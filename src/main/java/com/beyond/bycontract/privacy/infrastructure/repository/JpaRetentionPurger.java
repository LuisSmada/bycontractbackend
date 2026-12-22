package com.beyond.bycontract.privacy.infrastructure.repository;

import com.beyond.bycontract.privacy.domain.repository.RetentionPurger;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;

@Repository
public class JpaRetentionPurger implements RetentionPurger {

	@PersistenceContext
	private EntityManager em;

	@Override
	public int deleteExpiredPasswordResetTokens(LocalDateTime now) {
		return em.createQuery("DELETE FROM PasswordResetTokenEntity t WHERE t.expiryDate < :now")
				.setParameter("now", now).executeUpdate();
	}

	@Override
	public int deleteNotificationsCreatedBefore(LocalDateTime limit) {
		return em.createQuery("DELETE FROM NotificationEntity n WHERE n.createdAt < :limit")
				.setParameter("limit", limit).executeUpdate();
	}

	@Override
	public int deleteAuditLogsCreatedBefore(LocalDateTime limit) {
		return em.createQuery("DELETE FROM PrivacyAuditLogEntity l WHERE l.createdAt < :limit")
				.setParameter("limit", limit).executeUpdate();
	}

	@Override
	public int deleteSupportMessagesCreatedBefore(LocalDateTime limit) {
		return em.createQuery("DELETE FROM SupportMessageEntity m WHERE m.createdAt < :limit")
				.setParameter("limit", limit).executeUpdate();
	}
}
