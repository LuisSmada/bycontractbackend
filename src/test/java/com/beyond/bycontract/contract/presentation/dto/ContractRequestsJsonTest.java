package com.beyond.bycontract.contract.presentation.dto;

import com.beyond.bycontract.contract.application.dto.ContractTypeResponse;
import com.beyond.bycontract.contract.domain.model.ContractStatus;
import com.beyond.bycontract.contract.domain.model.ContractType;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Les corps ci-dessous sont ceux envoyés par le front (apiResponseType.ts / ContractEditor.tsx).
 * Même configuration Jackson que l'application : fail-on-unknown-properties=true.
 */
class ContractRequestsJsonTest {

	private static final ObjectMapper MAPPER = Jackson2ObjectMapperBuilder.json().failOnUnknownProperties(true).build();
	private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();
	private static final UUID COMPANY = UUID.randomUUID();

	private static String createBody(String value) {
		return """
				{
				  "name": "Contrat de prestation",
				  "contractType": "SERVICE",
				  "status": "DRAFT",
				  "effectiveDate": "2026-12-01",
				  "expirationDate": "2027-12-01",
				  "noticePeriodDays": 90,
				  "autoRenew": true,
				  "value": %s,
				  "idCompany": "%s",
				  "idParticularStakeholder": null,
				  "idTemplate": null,
				  "bodyJson": { "type": "doc", "content": [] },
				  "bodyText": "texte brut"
				}""".formatted(value, COMPANY);
	}

	@Test
	void createPayloadFromTheFrontIsAccepted() throws Exception {
		CreateContractRequest request = MAPPER.readValue(createBody("\"50000\""), CreateContractRequest.class);

		assertTrue(VALIDATOR.validate(request).isEmpty());
		assertEquals(new BigDecimal("50000"), request.value());
		assertEquals(90, request.noticePeriodDays());
		assertEquals(LocalDate.of(2027, 12, 1), request.expirationDate());
		assertEquals(ContractStatus.DRAFT, request.status());
	}

	@Test
	void createPayloadAcceptsEmptyOrNullValue() throws Exception {
		assertNull(MAPPER.readValue(createBody("\"\""), CreateContractRequest.class).value());
		assertNull(MAPPER.readValue(createBody("null"), CreateContractRequest.class).value());
	}

	@Test
	void createPayloadAcceptsNullNoticePeriod() throws Exception {
		CreateContractRequest request = MAPPER.readValue(createBody("\"1\"").replace("\"noticePeriodDays\": 90", "\"noticePeriodDays\": null"), CreateContractRequest.class);

		assertNull(request.noticePeriodDays());
		assertTrue(VALIDATOR.validate(request).isEmpty());
	}

	@Test
	void createPayloadRejectsServerOnlyStatusAtTheDomainLevelNotAtParsing() throws Exception {
		// Le JSON est valide ; c'est Contract.create qui refuse SIGNED (400)
		CreateContractRequest request = MAPPER.readValue(createBody("\"1\"").replace("\"DRAFT\"", "\"SIGNED\""), CreateContractRequest.class);
		assertEquals(ContractStatus.SIGNED, request.status());
	}

	@Test
	void patchAcceptsPartialPayloads() throws Exception {
		UpdateContractRequest archive = MAPPER.readValue("{ \"archived\": true }", UpdateContractRequest.class);
		assertTrue(VALIDATOR.validate(archive).isEmpty());
		assertEquals(Boolean.TRUE, archive.archived());
		assertNull(archive.name());

		UpdateContractRequest status = MAPPER.readValue("{ \"status\": \"AWAITING_SIGNATURE\" }", UpdateContractRequest.class);
		assertEquals(ContractStatus.AWAITING_SIGNATURE, status.status());
	}

	@Test
	void theRemovedInReviewStatusIsRejected() {
		assertThrows(Exception.class, () -> MAPPER.readValue("{ \"status\": \"IN_REVIEW\" }", UpdateContractRequest.class));
	}

	@Test
	void everyContractTypeIsAcceptedByCreateAndPatchAndHasACatalogEntry() throws Exception {
		for (ContractType type : ContractType.values()) {
			CreateContractRequest create = MAPPER.readValue(createBody("\"1\"").replace("\"SERVICE\"", "\"" + type.name() + "\""), CreateContractRequest.class);
			assertEquals(type, create.contractType());

			UpdateContractRequest patch = MAPPER.readValue("{ \"contractType\": \"" + type.name() + "\" }", UpdateContractRequest.class);
			assertEquals(type, patch.contractType());

			ContractTypeResponse entry = ContractTypeResponse.from(type);
			assertFalse(entry.label().isBlank());
			assertNotNull(entry.category());
		}
		assertThrows(Exception.class, () -> MAPPER.readValue(createBody("\"1\"").replace("\"SERVICE\"", "\"UNKNOWN\""), CreateContractRequest.class));
	}

	@Test
	void patchAcceptsTheFullBodyWithoutIdTemplate() throws Exception {
		String body = createBody("\"50000\"").replace("\"idTemplate\": null,", "");
		UpdateContractRequest request = MAPPER.readValue(body, UpdateContractRequest.class);

		assertTrue(VALIDATOR.validate(request).isEmpty());
		assertEquals(true, request.autoRenew());
		assertEquals(LocalDate.of(2027, 12, 1), request.expirationDate());
		assertEquals(new BigDecimal("50000"), request.value());
	}
}
