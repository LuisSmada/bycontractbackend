package com.beyond.bycontract.letter.domain.model;

import com.beyond.bycontract.contract.domain.exception.ContractStateException;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class LetterTest {

	private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 29, 9, 0);

	private static Letter letter(LocalDate noticeDeadline) {
		return Letter.create(UUID.randomUUID(), null, UUID.randomUUID(), LetterKind.NON_RENEWAL, "Lettre", null, "texte", NOW.toLocalDate(),
				noticeDeadline, LocalDate.of(2027, 3, 31), NOW);
	}

	@Test
	void aDraftOrASignedLetterCanBeMarkedSentAndThenIsFrozen() {
		Letter draft = letter(null);
		draft.markSent(NOW.toLocalDate(), SendingMethod.EMAIL, NOW);
		assertEquals(LetterStatus.SENT, draft.getStatus());
		assertEquals(SendingMethod.EMAIL, draft.getSentMethod());
		assertThrows(ContractStateException.class, draft::assertEditable);

		Letter signed = letter(null);
		signed.markAwaitingSignature(NOW);
		signed.markSigned("key.pdf", NOW);
		signed.markSent(NOW.toLocalDate(), null, NOW);
		assertEquals(LetterStatus.SENT, signed.getStatus());
		assertEquals("key.pdf", signed.getSignedPdfKey());
	}

	@Test
	void aLetterBeingSignedOrAlreadySentCannotBeMarkedSent() {
		Letter awaiting = letter(null);
		awaiting.markAwaitingSignature(NOW);
		assertThrows(ContractStateException.class, () -> awaiting.markSent(NOW.toLocalDate(), null, NOW));

		Letter sent = letter(null);
		sent.markSent(NOW.toLocalDate(), null, NOW);
		assertThrows(ContractStateException.class, () -> sent.markSent(NOW.toLocalDate(), null, NOW));
	}

	@Test
	void sentLateMeansAfterTheNoticeDeadline() {
		LocalDate deadline = LocalDate.of(2026, 12, 31);

		Letter onTheLastDay = letter(deadline);
		onTheLastDay.markSent(deadline, null, NOW);
		assertFalse(onTheLastDay.wasSentLate());

		Letter late = letter(deadline);
		late.markSent(deadline.plusDays(1), null, NOW);
		assertTrue(late.wasSentLate());

		Letter noNotice = letter(null);
		noNotice.markSent(deadline.plusYears(5), null, NOW);
		assertFalse(noNotice.wasSentLate());
	}
}
