package com.beyond.bycontract.email.domain.repository;

import com.beyond.bycontract.email.domain.model.DeadlineReminder;
import com.beyond.bycontract.email.domain.model.SupportConfirmation;
import com.beyond.bycontract.email.domain.model.SupportEmail;
import com.beyond.bycontract.email.domain.model.WeeklyDigest;

public interface EmailRepository {
    void sendPasswordResetEmail(String email, String resetUrl);
    void sendTrialEndingEmail(String toEmail, String firstName, String frontEndUrl);
    void sendPaymentFailedEmail(String toEmail, String firstName, String invoiceUrl);
    void sendSubscriptionCanceledEmail(String toEmail, String firstName, String frontEndUrl);
    void sendTrialExpiredEmail(String toEmail, String firstName, String frontEndUrl);

    void sendOtpEmail(String to, String firstName, String otpCode);

    // Les e-mails récurrents portent un lien de désinscription (et les en-têtes List-Unsubscribe)
    void sendWeeklyDigestEmail(String toEmail, String firstName, WeeklyDigest digest, String frontEndUrl, String unsubscribeUrl);

    void sendDeadlineReminderEmail(String toEmail, String firstName, DeadlineReminder reminder, String unsubscribeUrl);

    /** Envoi synchrone : l'échec remonte à l'appelant, qui décide de retenter. */
    void sendSupportMessageEmail(SupportEmail email);

    /** Accusé de réception à l'utilisateur, envoyé en arrière-plan : son échec n'est jamais bloquant. */
    void sendSupportConfirmationEmail(SupportConfirmation confirmation);
}
