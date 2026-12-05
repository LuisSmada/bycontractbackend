package com.beyond.bycontract.deadline.presentation.dto;

import com.beyond.bycontract.deadline.domain.model.DeadlineOutcome;
import com.beyond.bycontract.deadline.domain.model.DeadlineStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

/** Corps envoyés par le front, avec la même configuration Jackson que l'application (propriétés inconnues refusées). */
class DeadlineRequestsJsonTest {

	private static final ObjectMapper MAPPER = Jackson2ObjectMapperBuilder.json().failOnUnknownProperties(true).build();
	private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();

	@Test
	void closingBodyIsAccepted() throws Exception {
		UpdateDeadlineRequest request = MAPPER.readValue("""
				{ "status": "DONE", "outcome": "NOT_RENEWED", "outcomeNote": "Résilié par courrier recommandé", "reminderDate": "2027-01-15" }
				""", UpdateDeadlineRequest.class);

		assertTrue(VALIDATOR.validate(request).isEmpty());
		assertEquals(DeadlineStatus.DONE, request.status());
		assertEquals(DeadlineOutcome.NOT_RENEWED, request.outcome());
		assertEquals(LocalDate.of(2027, 1, 15), request.reminderDate());
	}

	@Test
	void reopeningAndPartialBodiesAreAccepted() throws Exception {
		assertEquals(DeadlineStatus.OPEN, MAPPER.readValue("{ \"status\": \"OPEN\" }", UpdateDeadlineRequest.class).status());
		assertNull(MAPPER.readValue("{ \"reminderDate\": \"2027-01-15\" }", UpdateDeadlineRequest.class).status());
	}

	@Test
	void outcomeNoteIsLimitedTo500Characters() throws Exception {
		UpdateDeadlineRequest request = MAPPER.readValue("{ \"outcomeNote\": \"" + "x".repeat(501) + "\" }", UpdateDeadlineRequest.class);

		assertFalse(VALIDATOR.validate(request).isEmpty());
	}

	@Test
	void unknownOutcomeIsRejected() {
		assertThrows(Exception.class, () -> MAPPER.readValue("{ \"outcome\": \"WHATEVER\" }", UpdateDeadlineRequest.class));
	}
}
