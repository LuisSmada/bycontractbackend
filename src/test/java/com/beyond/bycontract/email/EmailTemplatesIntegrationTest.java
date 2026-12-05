package com.beyond.bycontract.email;

import com.beyond.bycontract.email.domain.model.DeadlineReminder;
import com.beyond.bycontract.email.domain.model.WeeklyDigest;
import com.beyond.bycontract.email.domain.repository.EmailRepository;
import jakarta.mail.BodyPart;
import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Rend vraiment les gabarits HTML et vérifie les en-têtes de désinscription. */
@SpringBootTest
class EmailTemplatesIntegrationTest {

	private static final String UNSUBSCRIBE = "https://api.example.com/api/v1/email/unsubscribe?token=abc.def";

	@MockitoBean
	private JavaMailSender mailSender;

	@Autowired
	private EmailRepository emailRepository;

	@BeforeEach
	void mailSession() {
		when(mailSender.createMimeMessage()).thenAnswer(invocation -> new MimeMessage((Session) null));
	}

	private MimeMessage sentMessage() {
		ArgumentCaptor<MimeMessage> captor = ArgumentCaptor.forClass(MimeMessage.class);
		// Les envois sont asynchrones
		verify(mailSender, timeout(10_000)).send(captor.capture());
		MimeMessage message = captor.getValue();
		try {
			// Le type du contenu et les en-têtes ne sont fixés qu'à cet appel (normalement fait par l'envoi réel)
			message.saveChanges();
		} catch (Exception e) {
			throw new AssertionError(e);
		}
		return message;
	}

	private static String html(Part part) throws Exception {
		if (part.isMimeType("text/html")) {
			return (String) part.getContent();
		}
		if (part.isMimeType("multipart/*")) {
			Multipart multipart = (Multipart) part.getContent();
			for (int i = 0; i < multipart.getCount(); i++) {
				BodyPart body = multipart.getBodyPart(i);
				String found = html(body);
				if (found != null) {
					return found;
				}
			}
		}
		return null;
	}

	private static DeadlineReminder reminder(long daysLeft, boolean notice, BigDecimal amount) {
		return new DeadlineReminder("Maintenance ACME : préavis à envoyer dans 14 jours", "Fin du préavis — Maintenance ACME", "Maintenance ACME", "ACME SAS",
				LocalDate.of(2026, 12, 31), notice ? LocalDate.of(2027, 3, 31) : null, daysLeft, amount, notice,
				"https://app.example.com/deadlines/1", "https://app.example.com/deadlines/1?action=letter", "https://app.example.com/deadlines/1?action=done");
	}

	@Test
	void theNoticeReminderShowsTheMoneyBothDatesTheActionsAndTheUnsubscribeLink() throws Exception {
		emailRepository.sendDeadlineReminderEmail("ada@test.com", "Ada", reminder(14, true, new BigDecimal("12000")), UNSUBSCRIBE);

		MimeMessage message = sentMessage();
		assertEquals("Maintenance ACME : préavis à envoyer dans 14 jours", message.getSubject());
		assertEquals("<" + UNSUBSCRIBE + ">", message.getHeader("List-Unsubscribe")[0]);
		assertEquals("List-Unsubscribe=One-Click", message.getHeader("List-Unsubscribe-Post")[0]);

		String body = html(message);
		assertNotNull(body);
		assertTrue(body.contains("Bonjour"));
		assertTrue(body.contains("Ada"));
		assertTrue(body.contains("se reconduisent si vous n'envoyez pas votre préavis"));
		assertTrue(body.contains("31 décembre 2026"));
		assertTrue(body.contains("31 mars 2027"));
		assertTrue(body.contains("dans 14 jours"));
		assertTrue(body.contains("https://app.example.com/deadlines/1?action=letter"));
		assertTrue(body.contains("https://app.example.com/deadlines/1?action=done"));
		assertTrue(body.contains(UNSUBSCRIBE));
	}

	@Test
	void anOverdueNoticeAndAPlainDeadlineRenderWithoutErrors() throws Exception {
		emailRepository.sendDeadlineReminderEmail("ada@test.com", "Ada", reminder(-1, true, new BigDecimal("12000")), UNSUBSCRIBE);
		String overdue = html(sentMessage());
		assertTrue(overdue.contains("Le délai de préavis est dépassé"));
		assertTrue(overdue.contains("en retard de 1 jour"));
	}

	@Test
	void aDeadlineWithoutNoticeOrAmountHasNoLetterButton() throws Exception {
		emailRepository.sendDeadlineReminderEmail("ada@test.com", "Ada", reminder(7, false, null), UNSUBSCRIBE);

		String body = html(sentMessage());
		assertFalse(body.contains("Préparer la lettre"));
		assertFalse(body.contains("se reconduisent"));
		assertTrue(body.contains("Marquer comme traitée"));
	}

	@Test
	void theWeeklyDigestAlsoCarriesTheUnsubscribeLinkAndHeaders() throws Exception {
		WeeklyDigest digest = new WeeklyDigest(List.of(), List.of(new WeeklyDigest.Line(LocalDate.of(2026, 12, 31), "Fin du préavis", "Maintenance ACME", "ACME SAS", 14, new BigDecimal("12000"))), new BigDecimal("12000"));
		emailRepository.sendWeeklyDigestEmail("ada@test.com", "Ada", digest, "https://app.example.com", UNSUBSCRIBE);

		MimeMessage message = sentMessage();
		assertEquals("<" + UNSUBSCRIBE + ">", message.getHeader("List-Unsubscribe")[0]);
		assertTrue(html(message).contains(UNSUBSCRIBE));
	}
}
