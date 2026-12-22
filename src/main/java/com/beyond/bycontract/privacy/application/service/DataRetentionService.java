package com.beyond.bycontract.privacy.application.service;

import com.beyond.bycontract.privacy.domain.repository.RetentionPurger;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * Applique les durées de conservation :
 * - jetons de réinitialisation de mot de passe expirés ;
 * - notifications de plus de {@code app.retention.notifications-days} jours ;
 * - journal d'audit RGPD de plus de {@code app.retention.audit-log-days} jours ;
 * - messages au support de plus de {@code app.retention.support-messages-days} jours.
 * Les inscriptions non confirmées expirées sont déjà purgées par RegistrationOtpService.
 */
@Service
@Slf4j
public class DataRetentionService {

	private final RetentionPurger purger;
	private final Clock clock;
	private final int notificationsDays;
	private final int auditLogDays;
	private final int supportMessagesDays;

	public DataRetentionService(
			RetentionPurger purger,
			Clock clock,
			@Value("${app.retention.notifications-days:365}") int notificationsDays,
			@Value("${app.retention.audit-log-days:365}") int auditLogDays,
			@Value("${app.retention.support-messages-days:365}") int supportMessagesDays
	) {
		this.purger = purger;
		this.clock = clock;
		this.notificationsDays = notificationsDays;
		this.auditLogDays = auditLogDays;
		this.supportMessagesDays = supportMessagesDays;
	}

	@Transactional
	public void applyRetention() {
		LocalDateTime now = LocalDateTime.now(clock);

		// Les jetons sont horodatés avec l'heure du serveur (PasswordResetToken.isExpired) : on les compare à la même horloge,
		// sinon sur un serveur en UTC un jeton encore valide serait supprimé par la tâche de 03:30 (Paris)
		int tokens = purger.deleteExpiredPasswordResetTokens(LocalDateTime.now());
		int notifications = purger.deleteNotificationsCreatedBefore(now.minusDays(notificationsDays));
		int auditLogs = purger.deleteAuditLogsCreatedBefore(now.minusDays(auditLogDays));
		int supportMessages = purger.deleteSupportMessagesCreatedBefore(now.minusDays(supportMessagesDays));

		log.info("Conservation des données : {} jeton(s), {} notification(s), {} ligne(s) d'audit, {} message(s) au support supprimé(s)", tokens, notifications, auditLogs, supportMessages);
	}
}
