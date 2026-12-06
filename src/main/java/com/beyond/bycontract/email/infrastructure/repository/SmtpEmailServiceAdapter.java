package com.beyond.bycontract.email.infrastructure.repository;

import com.beyond.bycontract.email.domain.model.DeadlineReminder;
import com.beyond.bycontract.email.domain.model.WeeklyDigest;
import com.beyond.bycontract.email.domain.repository.EmailRepository;
import com.beyond.bycontract.shared.exception.ExternalServiceException;
import com.beyond.bycontract.shared.utils.EuroFormat;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class SmtpEmailServiceAdapter implements EmailRepository {

    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRANCE);

    private final JavaMailSender mailSender;
    private final SpringTemplateEngine templateEngine;

    private void sendHtmlEmail(String toEmail, String subject, String templateName, Context context) {
        sendHtmlEmail(toEmail, subject, templateName, context, null);
    }

    private void sendHtmlEmail(String toEmail, String subject, String templateName, Context context, String unsubscribeUrl) {
        try {
            MimeMessage message = mailSender.createMimeMessage();
            // True activates "multipart" mode (mandatory to attach images)
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            helper.setFrom("contact@groupebeyond.com");
            helper.setTo(toEmail);
            helper.setSubject(subject);
            if (unsubscribeUrl != null) {
                // Désinscription en un clic proposée par les clients de messagerie (RFC 8058)
                message.addHeader("List-Unsubscribe", "<" + unsubscribeUrl + ">");
                message.addHeader("List-Unsubscribe-Post", "List-Unsubscribe=One-Click");
                context.setVariable("unsubscribeUrl", unsubscribeUrl);
            }

            // Generate final HTML code (will find the file emails/templateName.html)
            String htmlContent = templateEngine.process("emails/"+ templateName, context);
            // true says at Spring that the text is HTML
            helper.setText(htmlContent, true);

            // Attach the logo the invisible manner (Inline)
            // Le nom "logoImage" DOIT correspondre au "cid:logoImage" dans le HTML
            ClassPathResource logo = new ClassPathResource("static/images/logo.png");
            helper.addInline("logoImage", logo);

            mailSender.send(message);
            log.info("Email '{}' envoye avec succes", templateName);
        }catch (MessagingException e) {
            // L'adresse du destinataire est une donnée personnelle : elle ne doit pas apparaître dans les logs
            log.error("Échec de l'envoi de l'email '{}'", templateName, e);
            throw new ExternalServiceException("Erreur technique lors de l'envoi de l'email.", e);
        }
    }

    @Async
    @Override
    public void sendPasswordResetEmail(String toEmail, String resetUrl) {
        Context context = new Context();
        context.setVariable("resetUrl", resetUrl);
        sendHtmlEmail(toEmail, "Réinitialisation de votre mot de passe - BYCONTRACT", "reset-password", context);
    }

    @Async
    @Override
    public void sendTrialEndingEmail(String toEmail, String firstName, String frontEndUrl) {
        Context context = new Context();
        context.setVariable("firstName", firstName);
        context.setVariable("frontEndUrl", frontEndUrl);
        sendHtmlEmail(toEmail, "Votre essai gratuit se termine dans 3 jours - BYCONTRACT", "trial-ending", context);
    }

    @Async
    @Override
    public void sendPaymentFailedEmail(String toEmail, String firstName, String invoiceUrl) {
        Context context = new Context();
        context.setVariable("firstName", firstName);
        context.setVariable("invoiceUrl", invoiceUrl);
        sendHtmlEmail(toEmail, "Action requise : Échec de votre paiement - BYCONTRACT", "payment-failed", context);
    }

    @Async
    @Override
    public void sendSubscriptionCanceledEmail(String toEmail, String firstName, String frontEndUrl) {
        Context context = new Context();
        context.setVariable("firstName", firstName);
        context.setVariable("frontEndUrl", frontEndUrl);
        sendHtmlEmail(toEmail, "Confirmation d'annulation de votre abonnement - BYCONTRACT", "subscription-canceled", context);
    }

    @Async
    @Override
    public void sendTrialExpiredEmail(String toEmail, String firstName, String frontEndUrl) {
        Context context = new Context();
        context.setVariable("firstName", firstName);
        context.setVariable("frontEndUrl", frontEndUrl);
        sendHtmlEmail(toEmail, "Votre essai gratuit est terminé - BYCONTRACT", "trial-expired", context);
    }

    @Async
    @Override
    public void sendWeeklyDigestEmail(String toEmail, String firstName, WeeklyDigest digest, String frontEndUrl, String unsubscribeUrl) {
        Context context = new Context();
        context.setVariable("firstName", firstName);
        context.setVariable("frontEndUrl", frontEndUrl);
        context.setVariable("overdue", digest.overdue().stream().map(this::toView).toList());
        context.setVariable("upcoming", digest.upcoming().stream().map(this::toView).toList());
        context.setVariable("amountAtStake", digest.amountAtStake() == null ? null : formatEuros(digest.amountAtStake()));
        int count = digest.overdue().size() + digest.upcoming().size();
        sendHtmlEmail(toEmail, "Vos échéances de la semaine (" + count + ") - BYCONTRACT", "weekly-digest", context, unsubscribeUrl);
    }

    // Volontairement synchrone (pas de @Async) : l'appelant est le job quotidien et doit connaître l'échec pour retenter le rappel
    @Override
    public void sendDeadlineReminderEmail(String toEmail, String firstName, DeadlineReminder reminder, String unsubscribeUrl) {
        Context context = new Context();
        context.setVariable("firstName", firstName);
        context.setVariable("title", reminder.title());
        context.setVariable("contractName", reminder.contractName());
        context.setVariable("partyName", reminder.partyName());
        context.setVariable("dueDate", DATE_FORMAT.format(reminder.dueDate()));
        context.setVariable("contractEndDate", reminder.contractEndDate() == null ? null : DATE_FORMAT.format(reminder.contractEndDate()));
        context.setVariable("when", describeDays(reminder.daysLeft()));
        context.setVariable("overdue", reminder.daysLeft() < 0);
        context.setVariable("noticeDeadline", reminder.noticeDeadline());
        context.setVariable("amountAtStake", reminder.amountAtStake() == null ? null : formatEuros(reminder.amountAtStake()));
        context.setVariable("deadlineUrl", reminder.deadlineUrl());
        context.setVariable("letterUrl", reminder.letterUrl());
        context.setVariable("doneUrl", reminder.doneUrl());
        sendHtmlEmail(toEmail, reminder.subject(), "deadline-reminder", context, unsubscribeUrl);
    }

    private Map<String, Object> toView(WeeklyDigest.Line line) {
        Map<String, Object> view = new HashMap<>();
        view.put("date", DATE_FORMAT.format(line.dueDate()));
        view.put("title", line.title());
        view.put("contractName", line.contractName());
        view.put("partyName", line.partyName());
        view.put("amount", line.amountAtStake() == null ? null : formatEuros(line.amountAtStake()));
        view.put("overdue", line.daysLeft() < 0);
        view.put("when", describeDays(line.daysLeft()));
        return view;
    }

    static String describeDays(long daysLeft) {
        if (daysLeft < 0) {
            long late = -daysLeft;
            return "en retard de " + late + (late > 1 ? " jours" : " jour");
        }
        if (daysLeft == 0) {
            return "aujourd'hui";
        }
        return "dans " + daysLeft + (daysLeft > 1 ? " jours" : " jour");
    }

    // Ex. « 12 000 € » ; espaces insécables pour que le montant ne soit jamais coupé en fin de ligne
    static String formatEuros(BigDecimal amount) {
        return EuroFormat.format(amount);
    }

    @Async
    @Override
    public void sendOtpEmail(String to, String firstName, String otpCode) {
        Context context = new Context();
        context.setVariable("firstName", firstName);
        context.setVariable("otpCode", otpCode);
        sendHtmlEmail(to, "Votre code de vérification : " + otpCode + " - BYCONTRACT", "otp-verification", context);
    }
}
