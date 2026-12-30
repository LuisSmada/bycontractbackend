package com.beyond.bycontract.email;

import com.beyond.bycontract.contract.domain.model.ContractCurrency;
import com.beyond.bycontract.email.domain.model.DeadlineReminder;
import com.beyond.bycontract.email.domain.model.SupportConfirmation;
import com.beyond.bycontract.email.domain.model.SupportEmail;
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
@SpringBootTest(properties = "app.mail.from=noreply@example.com")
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
				LocalDate.of(2026, 12, 31), notice ? LocalDate.of(2027, 3, 31) : null, daysLeft, amount, ContractCurrency.EUR, notice,
				"https://app.example.com/deadlines/1", "https://app.example.com/deadlines/1?action=letter", "https://app.example.com/deadlines/1?action=done");
	}

	private static String text(Part part) throws Exception {
		if (part.isMimeType("text/plain")) {
			return (String) part.getContent();
		}
		if (part.isMimeType("multipart/*")) {
			Multipart multipart = (Multipart) part.getContent();
			for (int i = 0; i < multipart.getCount(); i++) {
				String found = text(multipart.getBodyPart(i));
				if (found != null) {
					return found;
				}
			}
		}
		return null;
	}

	private static SupportEmail supportEmail(String replyTo, String userName, String message) {
		return new SupportEmail("support@example.com", replyTo, "Un problème technique", message, java.util.UUID.fromString("00000000-0000-0000-0000-000000000001"),
				java.util.UUID.fromString("00000000-0000-0000-0000-000000000002"), userName, "/fr/contracts", "past_due", java.time.LocalDateTime.of(2026, 12, 21, 10, 30));
	}

	@Test
	void theSupportEmailComesFromTheApplicationDomainWithTheAccountAsReplyTo() throws Exception {
		emailRepository.sendSupportMessageEmail(supportEmail("ada@test.com", "Ada Lovelace", "Le PDF ne se télécharge pas."));

		MimeMessage message = sentMessage();
		assertEquals("[BYCONTRACT] Un problème technique", message.getSubject());
		assertEquals("noreply@example.com", ((jakarta.mail.internet.InternetAddress) message.getFrom()[0]).getAddress());
		assertEquals("support@example.com", ((jakarta.mail.internet.InternetAddress) message.getAllRecipients()[0]).getAddress());
		assertEquals("ada@test.com", ((jakarta.mail.internet.InternetAddress) message.getReplyTo()[0]).getAddress());

		String body = html(message);
		assertTrue(body.contains("Le PDF ne se télécharge pas."));
		assertTrue(body.contains("past_due"));
		assertTrue(body.contains("/fr/contracts"));
		assertTrue(body.contains("00000000-0000-0000-0000-000000000002"));
		assertTrue(body.contains("00000000-0000-0000-0000-000000000001"));
		assertTrue(text(message).startsWith("Le PDF ne se télécharge pas."));
	}

	@Test
	void theSupportEmailFollowsTheBrandLayoutAndOffersAOneClickReply() throws Exception {
		emailRepository.sendSupportMessageEmail(supportEmail("ada@test.com", "Ada Lovelace", "Le PDF ne se télécharge pas."));

		MimeMessage message = sentMessage();
		String body = html(message);
		assertTrue(body.contains("cid:logoImage"));
		assertTrue(body.contains("brand-accent"));
		assertTrue(body.contains("Groupe BEYOND"));
		assertTrue(body.contains("mailto:ada@test.com"));
		assertTrue(body.contains("Un problème technique"));
		// Le logo est bien joint au message, sinon l'image apparaît cassée
		assertTrue(hasInlinePart(message, "<logoImage>"));
	}

	@Test
	void theConfirmationComesFromTheNoReplyAddressToTheUserAndRepeatsTheirMessage() throws Exception {
		emailRepository.sendSupportConfirmationEmail(new SupportConfirmation("ada@test.com", "Ada", "Un problème technique",
				"Le PDF ne se télécharge pas.\n<script>alert(1)</script>", java.util.UUID.fromString("abcdef12-0000-0000-0000-000000000001"),
				java.time.LocalDateTime.of(2026, 12, 21, 10, 30)));

		MimeMessage message = sentMessage();
		assertEquals("Nous avons bien reçu votre message - BYCONTRACT", message.getSubject());
		assertEquals("noreply@example.com", ((jakarta.mail.internet.InternetAddress) message.getFrom()[0]).getAddress());
		assertEquals("ada@test.com", ((jakarta.mail.internet.InternetAddress) message.getAllRecipients()[0]).getAddress());
		assertEquals("auto-generated", message.getHeader("Auto-Submitted")[0]);
		assertNull(message.getHeader("List-Unsubscribe"));

		String body = html(message);
		assertTrue(body.contains("cid:logoImage"));
		assertTrue(body.contains("Bonjour"));
		assertTrue(body.contains("Ada"));
		assertTrue(body.contains("bien été transmis"));
		assertTrue(body.contains("ne pas y répondre"));
		assertTrue(body.contains("ABCDEF12"));
		assertTrue(body.contains("21 décembre 2026"));
		assertTrue(body.contains("Le PDF ne se télécharge pas."));
		assertFalse(body.contains("<script>"));
		assertTrue(body.contains("&lt;script&gt;"));
	}

	private static boolean hasInlinePart(Part part, String contentId) throws Exception {
		if (part.isMimeType("multipart/*")) {
			Multipart multipart = (Multipart) part.getContent();
			for (int i = 0; i < multipart.getCount(); i++) {
				if (hasInlinePart(multipart.getBodyPart(i), contentId)) {
					return true;
				}
			}
			return false;
		}
		String[] ids = part.getHeader("Content-ID");
		return ids != null && ids.length > 0 && contentId.equals(ids[0]);
	}

	@Test
	void lineBreaksInTheMessageOrTheNameNeverCreateAHeaderAndHtmlIsEscaped() throws Exception {
		emailRepository.sendSupportMessageEmail(supportEmail("ada@test.com", "Ada\r\nBcc: pirate@x.y",
				"Bonjour\r\nBcc: x@y.z\n<script>alert(1)</script>"));

		MimeMessage message = sentMessage();
		assertNull(message.getHeader("Bcc"));
		assertEquals("[BYCONTRACT] Un problème technique", message.getSubject());

		String body = html(message);
		assertFalse(body.contains("<script>"));
		assertTrue(body.contains("&lt;script&gt;"));
		// Le message reste lisible tel quel dans le corps
		assertTrue(body.contains("Bcc: x@y.z"));
	}

	@Test
	void anAccountAddressWithLineBreaksNeverCreatesAHeader() throws Exception {
		emailRepository.sendSupportMessageEmail(supportEmail("ada@test.com\r\nBcc: pirate@x.y", "Ada", "Bonjour"));

		MimeMessage message = sentMessage();
		assertNull(message.getHeader("Bcc"));
		assertNotNull(html(message));
	}

	@Test
	void theSenderComesFromTheConfiguration() throws Exception {
		emailRepository.sendDeadlineReminderEmail("ada@test.com", "Ada", reminder(7, false, null), UNSUBSCRIBE);

		assertEquals("noreply@example.com", ((jakarta.mail.internet.InternetAddress) sentMessage().getFrom()[0]).getAddress());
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
		WeeklyDigest digest = new WeeklyDigest(List.of(), List.of(new WeeklyDigest.Line(LocalDate.of(2026, 12, 31), "Fin du préavis", "Maintenance ACME", "ACME SAS", 14, new BigDecimal("12000"), ContractCurrency.EUR)),
				List.of(new WeeklyDigest.Amount(ContractCurrency.EUR, new BigDecimal("12000"))));
		emailRepository.sendWeeklyDigestEmail("ada@test.com", "Ada", digest, "https://app.example.com", UNSUBSCRIBE);

		MimeMessage message = sentMessage();
		assertEquals("<" + UNSUBSCRIBE + ">", message.getHeader("List-Unsubscribe")[0]);
		assertTrue(html(message).contains(UNSUBSCRIBE));
	}
}
