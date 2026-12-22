package com.beyond.bycontract.privacy.domain.repository;

import java.time.LocalDateTime;

/** Suppression des données dont la durée de conservation est dépassée (art. 5.1.e RGPD). */
public interface RetentionPurger {

	int deleteExpiredPasswordResetTokens(LocalDateTime now);

	int deleteNotificationsCreatedBefore(LocalDateTime limit);

	int deleteAuditLogsCreatedBefore(LocalDateTime limit);

	int deleteSupportMessagesCreatedBefore(LocalDateTime limit);
}
