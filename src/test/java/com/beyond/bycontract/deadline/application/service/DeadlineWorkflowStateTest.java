package com.beyond.bycontract.deadline.application.service;

import com.beyond.bycontract.amendment.domain.model.Amendment;
import com.beyond.bycontract.amendment.domain.model.AmendmentStatus;
import com.beyond.bycontract.contract.domain.model.ContractTerms;
import com.beyond.bycontract.deadline.domain.model.Deadline;
import com.beyond.bycontract.deadline.domain.model.DeadlineOutcome;
import com.beyond.bycontract.deadline.domain.model.DeadlineType;
import com.beyond.bycontract.deadline.domain.model.DeadlineWorkflowState;
import com.beyond.bycontract.letter.domain.model.Letter;
import com.beyond.bycontract.letter.domain.model.LetterKind;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DeadlineWorkflowStateTest {

	private static final LocalDateTime T0 = LocalDateTime.of(2026, 11, 29, 9, 0);
	private static final UUID OWNER = UUID.randomUUID();
	private static final UUID CONTRACT = UUID.randomUUID();

	private static Deadline openDeadline() {
		return Deadline.system(CONTRACT, OWNER, DeadlineType.NOTICE_PERIOD, "Fin du préavis", LocalDate.of(2027, 1, 1), T0);
	}

	private static Letter letter(LocalDateTime createdAt) {
		return Letter.create(CONTRACT, null, OWNER, LetterKind.NON_RENEWAL, "Lettre", null, "texte", T0.toLocalDate(), null, null, createdAt);
	}

	private static Amendment amendment(LocalDateTime createdAt) {
		return Amendment.create(CONTRACT, null, OWNER, 1, "Avenant", null, null, new ContractTerms(null, null, null, null, null), null, "texte", createdAt);
	}

	@Test
	void anOpenDeadlineWithoutDocumentIsToHandle() {
		assertEquals(DeadlineWorkflowState.TO_HANDLE, DeadlineService.workflowState(openDeadline(), null, null));
	}

	@Test
	void aLetterDraftThenAwaitingSignatureThenSigned() {
		Letter letter = letter(T0);
		assertEquals(DeadlineWorkflowState.LETTER_DRAFT, DeadlineService.workflowState(openDeadline(), letter, null));

		letter.markAwaitingSignature(T0);
		assertEquals(DeadlineWorkflowState.LETTER_AWAITING_SIGNATURE, DeadlineService.workflowState(openDeadline(), letter, null));

		letter.markSigned("key.pdf", T0);
		assertEquals(DeadlineWorkflowState.LETTER_SIGNED, DeadlineService.workflowState(openDeadline(), letter, null));
	}

	@Test
	void theLatestDocumentWins() {
		Letter olderLetter = letter(T0);
		Amendment newerAmendment = amendment(T0.plusHours(1));
		assertEquals(DeadlineWorkflowState.AMENDMENT_DRAFT, DeadlineService.workflowState(openDeadline(), olderLetter, newerAmendment));

		Letter newerLetter = letter(T0.plusHours(2));
		assertEquals(DeadlineWorkflowState.LETTER_DRAFT, DeadlineService.workflowState(openDeadline(), newerLetter, newerAmendment));
	}

	@Test
	void anAmendmentSignedButNotYetInForceIsReportedAndAnAppliedOneIsNoLongerInProgress() {
		Amendment amendment = amendment(T0);
		amendment.markAwaitingSignature(T0);
		assertEquals(DeadlineWorkflowState.AMENDMENT_AWAITING_SIGNATURE, DeadlineService.workflowState(openDeadline(), null, amendment));

		amendment.markSigned("key.pdf", T0.toLocalDate(), T0);
		assertEquals(DeadlineWorkflowState.AMENDMENT_SIGNED, DeadlineService.workflowState(openDeadline(), null, amendment));

		amendment.markApplied(null, T0);
		assertEquals(AmendmentStatus.APPLIED, amendment.getStatus());
		assertEquals(DeadlineWorkflowState.TO_HANDLE, DeadlineService.workflowState(openDeadline(), null, amendment));
	}

	@Test
	void aClosedDeadlineIsClosedWhateverItsDocuments() {
		Deadline deadline = openDeadline();
		deadline.complete(OWNER, DeadlineOutcome.NOT_RENEWED, null, T0);

		assertEquals(DeadlineWorkflowState.CLOSED, DeadlineService.workflowState(deadline, letter(T0), null));
	}
}
