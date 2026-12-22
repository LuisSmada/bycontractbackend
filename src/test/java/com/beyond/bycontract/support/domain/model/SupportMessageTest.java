package com.beyond.bycontract.support.domain.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SupportMessageTest {

	private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 21, 10, 0);

	private static SupportMessage create(String category, String message, String pagePath) {
		return SupportMessage.create(UUID.randomUUID(), category, message, pagePath, NOW);
	}

	@Test
	void theMessageIsTrimmedAndTheCategoryParsed() {
		SupportMessage message = create("BUG", "  Le PDF ne se télécharge pas.  \n", "/fr/contracts");

		assertEquals("Le PDF ne se télécharge pas.", message.getMessage());
		assertEquals(SupportCategory.BUG, message.getCategory());
		assertEquals(SupportMessageStatus.RECEIVED, message.getStatus());
		assertEquals(0, message.getAttempts());
	}

	@Test
	void theLengthLimitCountsTheTrimmedMessage() {
		assertDoesNotThrow(() -> create("QUESTION", "  " + "a".repeat(2000) + "  ", null));
		assertThrows(IllegalArgumentException.class, () -> create("QUESTION", "a".repeat(2001), null));
		assertThrows(IllegalArgumentException.class, () -> create("QUESTION", "   \n  ", null));
		assertThrows(IllegalArgumentException.class, () -> create("QUESTION", null, null));
	}

	@Test
	void anUnknownCategoryIsRefusedWithTheAllowedValues() {
		for (String category : new String[]{"URGENT", "bug", "", null}) {
			IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () -> create(category, "Bonjour", null));
			assertTrue(error.getMessage().contains("QUESTION, BUG, BILLING, FEATURE"), error.getMessage());
		}
	}

	@Test
	void thePagePathKeepsNoQueryNoFragmentAndIsLimitedTo200Characters() {
		assertEquals("/fr/contracts", create("BUG", "x", "/fr/contracts?token=secret#top").getPagePath());
		assertNull(create("BUG", "x", "  ").getPagePath());
		assertNull(create("BUG", "x", "?only=query").getPagePath());
		assertNull(create("BUG", "x", null).getPagePath());
		assertThrows(IllegalArgumentException.class, () -> create("BUG", "x", "/" + "a".repeat(200)));
	}

	@Test
	void nulCharactersAreRemovedAndLineBreaksKept() {
		assertEquals("ligne 1\nligne 2", create("BUG", "ligne 1\u0000\nligne 2", null).getMessage());
	}

	@Test
	void failedSendsAreRetriedWithAGrowingDelayThenStop() {
		SupportMessage message = create("BUG", "x", null);

		message.markEmailFailed(NOW);
		assertEquals(SupportMessageStatus.EMAIL_FAILED, message.getStatus());
		assertEquals(NOW.plusMinutes(10), message.getNextAttemptAt());

		message.markEmailFailed(NOW);
		assertEquals(NOW.plusHours(2), message.getNextAttemptAt());

		message.markEmailFailed(NOW);
		assertEquals(3, message.getAttempts());
		assertNull(message.getNextAttemptAt());
		assertFalse(message.isEmailed());
	}

	@Test
	void aDeliveredMessageHasNoMoreAttempts() {
		SupportMessage message = create("BUG", "x", null);

		message.markEmailed(NOW);

		assertTrue(message.isEmailed());
		assertEquals(NOW, message.getEmailedAt());
		assertNull(message.getNextAttemptAt());
	}
}
