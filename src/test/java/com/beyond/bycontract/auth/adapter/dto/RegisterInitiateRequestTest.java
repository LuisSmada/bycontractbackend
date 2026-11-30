package com.beyond.bycontract.auth.adapter.dto;

import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegisterInitiateRequestTest {

	private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();

	@Test
	void registrationWithoutAcceptingTheTermsIsRejected() {
		var request = new RegisterInitiateRequest("Jeanne", "Durand", "jeanne@test.com", "motdepasse", false);

		var violations = VALIDATOR.validate(request);

		assertEquals(1, violations.size());
		assertTrue(violations.iterator().next().getMessage().contains("CGU"));
	}

	@Test
	void registrationAcceptingTheTermsIsValid() {
		assertTrue(VALIDATOR.validate(new RegisterInitiateRequest("Jeanne", "Durand", "jeanne@test.com", "motdepasse", true)).isEmpty());
	}
}
