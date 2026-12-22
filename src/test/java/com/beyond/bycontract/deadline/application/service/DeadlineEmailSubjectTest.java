package com.beyond.bycontract.deadline.application.service;

import com.beyond.bycontract.contract.domain.model.ContractCurrency;
import com.beyond.bycontract.deadline.domain.model.DeadlineType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DeadlineEmailSubjectTest {

	private static final BigDecimal TWELVE_THOUSAND = new BigDecimal("12000");
	private static final ContractCurrency EUR = ContractCurrency.EUR;
	private static final String MONEY = EUR.format(TWELVE_THOUSAND);

	@Test
	void noticeDeadlineStatesTheMoneyAndWhenToAct() {
		assertEquals("Maintenance ACME : " + MONEY + " se reconduisent, préavis à envoyer dans 14 jours",
				DeadlineEmailReminderService.subject(DeadlineType.NOTICE_PERIOD, "Maintenance ACME", "Fin du préavis", 14, TWELVE_THOUSAND, EUR));
		assertEquals("Maintenance ACME : préavis à envoyer aujourd'hui",
				DeadlineEmailReminderService.subject(DeadlineType.NOTICE_PERIOD, "Maintenance ACME", "Fin du préavis", 0, null, EUR));
		assertEquals("Maintenance ACME : préavis à envoyer dans 1 jour",
				DeadlineEmailReminderService.subject(DeadlineType.NOTICE_PERIOD, "Maintenance ACME", "Fin du préavis", 1, null, EUR));
	}

	@Test
	void anOverdueNoticeWarnsThatTheContractMayRenew() {
		assertEquals("Maintenance ACME : préavis dépassé, " + MONEY + " risquent de se reconduire",
				DeadlineEmailReminderService.subject(DeadlineType.NOTICE_PERIOD, "Maintenance ACME", "Fin du préavis", -1, TWELVE_THOUSAND, EUR));
		assertEquals("Maintenance ACME : préavis dépassé",
				DeadlineEmailReminderService.subject(DeadlineType.NOTICE_PERIOD, "Maintenance ACME", "Fin du préavis", -3, null, EUR));
	}

	@Test
	void renewalExpirationAndCustomDeadlines() {
		assertEquals("Maintenance ACME : " + MONEY + " se reconduisent dans 30 jours",
				DeadlineEmailReminderService.subject(DeadlineType.RENEWAL, "Maintenance ACME", "Reconduction", 30, TWELVE_THOUSAND, EUR));
		assertEquals("Maintenance ACME : reconduction dans 30 jours",
				DeadlineEmailReminderService.subject(DeadlineType.RENEWAL, "Maintenance ACME", "Reconduction", 30, null, EUR));
		assertEquals("Bail Paris : expiration dans 7 jours",
				DeadlineEmailReminderService.subject(DeadlineType.EXPIRATION, "Bail Paris", "Expiration", 7, null, EUR));
		assertEquals("Envoyer le devis — Maintenance ACME, dans 7 jours",
				DeadlineEmailReminderService.subject(DeadlineType.CUSTOM, "Maintenance ACME", "Envoyer le devis", 7, null, EUR));
	}

	@Test
	void theAmountKeepsTheCurrencyOfItsContract() {
		assertEquals("Lease London : 12\u00a0000\u00a0£ se reconduisent dans 30 jours",
				DeadlineEmailReminderService.subject(DeadlineType.RENEWAL, "Lease London", "Reconduction", 30, TWELVE_THOUSAND, ContractCurrency.GBP));
	}
}
