package com.beyond.bycontract.deadline.application.service;

import com.beyond.bycontract.contract.domain.model.ContractCurrency;
import com.beyond.bycontract.contract.domain.model.ContractStatus;
import com.beyond.bycontract.deadline.application.dto.DeadlineResponse;
import com.beyond.bycontract.deadline.domain.model.DeadlineSource;
import com.beyond.bycontract.deadline.domain.model.DeadlineStatus;
import com.beyond.bycontract.deadline.domain.model.DeadlineType;
import com.beyond.bycontract.deadline.domain.model.DeadlineUrgency;
import com.beyond.bycontract.deadline.domain.model.DeadlineWorkflowState;
import com.beyond.bycontract.email.domain.model.WeeklyDigest;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class WeeklyDigestServiceTest {

	private static DeadlineResponse deadline(UUID contractId, DeadlineType type, String amount, ContractCurrency currency) {
		BigDecimal value = new BigDecimal(amount);
		return new DeadlineResponse(UUID.randomUUID(), contractId, "Contrat", ContractStatus.ACTIVE, null, "Échéance", type, DeadlineSource.SYSTEM,
				LocalDate.of(2026, 12, 31), null, DeadlineStatus.OPEN, null, null, null, null, DeadlineWorkflowState.TO_HANDLE, null, null, null, 10L,
				DeadlineUrgency.URGENT, value, currency, value, null, null);
	}

	@Test
	void theDigestTotalsEachCurrencySeparatelyAndCountsAContractOnce() {
		UUID euros = UUID.randomUUID();
		UUID pounds = UUID.randomUUID();
		UUID moreEuros = UUID.randomUUID();

		WeeklyDigest digest = WeeklyDigestService.toDigest(List.of(
				deadline(euros, DeadlineType.NOTICE_PERIOD, "12000", ContractCurrency.EUR),
				deadline(euros, DeadlineType.RENEWAL, "12000", ContractCurrency.EUR),
				deadline(moreEuros, DeadlineType.RENEWAL, "3000", ContractCurrency.EUR),
				deadline(pounds, DeadlineType.RENEWAL, "5000", ContractCurrency.GBP)));

		assertEquals(2, digest.amountsAtStake().size());
		assertEquals(ContractCurrency.EUR, digest.amountsAtStake().get(0).currency());
		assertEquals(0, new BigDecimal("15000").compareTo(digest.amountsAtStake().get(0).value()));
		assertEquals(ContractCurrency.GBP, digest.amountsAtStake().get(1).currency());
		assertEquals(0, new BigDecimal("5000").compareTo(digest.amountsAtStake().get(1).value()));
		assertEquals(ContractCurrency.GBP, digest.upcoming().get(3).currency());
	}
}
