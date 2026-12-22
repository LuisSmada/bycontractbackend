package com.beyond.bycontract.deadline.application.service;

import com.beyond.bycontract.contract.domain.model.ContractCurrency;
import com.beyond.bycontract.contract.domain.model.ContractStatus;
import com.beyond.bycontract.deadline.application.dto.DeadlineResponse;
import com.beyond.bycontract.deadline.domain.model.DeadlineSource;
import com.beyond.bycontract.deadline.domain.model.DeadlineStatus;
import com.beyond.bycontract.deadline.domain.model.DeadlineType;
import com.beyond.bycontract.deadline.domain.model.DeadlineUrgency;
import com.beyond.bycontract.deadline.domain.model.DeadlineWorkflowState;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class IcsWriterTest {

	private static final Instant NOW = Instant.parse("2026-11-29T09:00:00Z");

	private DeadlineResponse deadline(String title, LocalDate due, LocalDate reminder, BigDecimal amount, ContractCurrency currency) {
		return new DeadlineResponse(UUID.fromString("11111111-1111-1111-1111-111111111111"), UUID.randomUUID(), "Contrat ACME", ContractStatus.ACTIVE,
				new DeadlineResponse.PartyDto("COMPANY", UUID.randomUUID(), "ACME SAS"), title, DeadlineType.RENEWAL, DeadlineSource.SYSTEM,
				due, reminder, DeadlineStatus.OPEN, null, null, null, null, DeadlineWorkflowState.TO_HANDLE, null, null, null, 14L,
				DeadlineUrgency.URGENT, amount, currency, amount, null, null);
	}

	private DeadlineResponse deadline(String title, LocalDate due, LocalDate reminder, BigDecimal amount) {
		return deadline(title, due, reminder, amount, ContractCurrency.EUR);
	}

	@Test
	void producesAValidCalendarWithAllDayEventsAndCrlfLineEndings() {
		String ics = IcsWriter.write(List.of(deadline("Reconduction tacite — ACME", LocalDate.of(2027, 3, 31), null, null)), NOW);

		assertTrue(ics.startsWith("BEGIN:VCALENDAR\r\nVERSION:2.0\r\n"));
		assertTrue(ics.endsWith("END:VCALENDAR\r\n"));
		assertFalse(ics.replace("\r\n", "").contains("\n"));
		assertTrue(ics.contains("UID:deadline-11111111-1111-1111-1111-111111111111@bycontract\r\n"));
		assertTrue(ics.contains("DTSTAMP:20261129T090000Z\r\n"));
		assertTrue(ics.contains("DTSTART;VALUE=DATE:20270331\r\n"));
		assertTrue(ics.contains("DTEND;VALUE=DATE:20270401\r\n"));
		// Une alarme la veille à 09:00 par défaut
		assertTrue(ics.contains("TRIGGER:-PT15H\r\n"));
	}

	@Test
	void showsTheAmountAtStakeInTheSummaryAndDescription() {
		String ics = IcsWriter.write(List.of(deadline("Reconduction", LocalDate.of(2027, 3, 31), null, new BigDecimal("12000"))), NOW);
		String unfolded = ics.replace("\r\n ", "");

		assertTrue(unfolded.contains("SUMMARY:Reconduction — 12\u00a0000\u00a0€\r\n"));
		assertTrue(unfolded.contains("Argent en jeu : 12\u00a0000\u00a0€"));
		assertTrue(unfolded.contains("Contrat : Contrat ACME\\nPartie : ACME SAS"));
	}

	@Test
	void writesTheAmountInTheCurrencyOfTheContract() {
		String ics = IcsWriter.write(List.of(deadline("Reconduction", LocalDate.of(2027, 3, 31), null, new BigDecimal("12000"), ContractCurrency.CHF)), NOW);
		String unfolded = ics.replace("\r\n ", "");

		assertTrue(unfolded.contains("SUMMARY:Reconduction — 12\u00a0000\u00a0CHF\r\n"));
		assertFalse(unfolded.contains("€"));
	}

	@Test
	void addsAnAbsoluteAlarmOnTheReminderDate() {
		String ics = IcsWriter.write(List.of(deadline("Préavis", LocalDate.of(2027, 3, 31), LocalDate.of(2027, 2, 8), null)), NOW);

		// 09:00 à Paris le 8 février (UTC+1) = 08:00 UTC
		assertTrue(ics.contains("TRIGGER;VALUE=DATE-TIME:20270208T080000Z\r\n"));
	}

	@Test
	void escapesSpecialCharactersInTextValues() {
		assertEquals("a\\;b\\,c\\\\d\\ne", IcsWriter.escape("a;b,c\\d\ne"));
	}

	@Test
	void foldsLongLinesAt75OctetsWithoutSplittingMultiByteCharacters() {
		String folded = IcsWriter.fold("SUMMARY:" + "é".repeat(120));

		for (String line : folded.split("\r\n")) {
			assertTrue(line.getBytes(StandardCharsets.UTF_8).length <= 75, "ligne trop longue : " + line.length());
		}
		assertEquals("SUMMARY:" + "é".repeat(120), folded.replace("\r\n ", ""));
	}

	@Test
	void anEmptyCalendarIsStillValid() {
		String ics = IcsWriter.write(List.of(), NOW);

		assertFalse(ics.contains("BEGIN:VEVENT"));
		assertTrue(ics.contains("END:VCALENDAR"));
	}
}
