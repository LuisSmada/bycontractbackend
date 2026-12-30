package com.beyond.bycontract.subscription.application.service;

import com.beyond.bycontract.subscription.application.dto.PlanResponse;
import com.beyond.bycontract.subscription.application.port.PaymentGateway;
import com.beyond.bycontract.subscription.application.port.PaymentGateway.Plan;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PlanCatalogTest {

	private static final Plan MONTHLY = new Plan("price_month", "prod_pro", "BYCONTRACT Pro", 1990, "EUR", "month", 1, "Toutes les fonctionnalités");
	private static final Plan YEARLY = new Plan("price_year", "prod_pro", "BYCONTRACT Pro", 19900, "EUR", "year", 1, " ");
	private static final Plan OTHER = new Plan("price_other", "prod_other", "Autre", 500, "EUR", "month", 1, null);
	private static final Plan TWO_DAYS = new Plan("price_test", "prod_test", "Essai 2 jours", 100, "EUR", "day", 2, null);
	private static final Plan QUARTERLY = new Plan("price_quarter", "prod_quarter", "Trimestriel", 4900, "EUR", "month", 3, null);

	private final PaymentGateway gateway = mock(PaymentGateway.class);

	private static class MutableClock extends Clock {
		Instant now = Instant.parse("2026-12-30T10:00:00Z");

		@Override
		public ZoneId getZone() {
			return ZoneId.of("Europe/Paris");
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return now;
		}
	}

	@Test
	void amountsAreInUnitsMonthlyComesFirstAndABlankDescriptionBecomesNull() {
		when(gateway.listPlans()).thenReturn(List.of(YEARLY, MONTHLY));

		List<PlanResponse> plans = new PlanCatalog(gateway, new MutableClock(), "").plans();

		assertEquals(List.of("price_month", "price_year"), plans.stream().map(PlanResponse::priceId).toList());
		assertEquals(new BigDecimal("19.90"), plans.get(0).amount());
		assertEquals("Toutes les fonctionnalités", plans.get(0).description());
		assertEquals(new BigDecimal("199.00"), plans.get(1).amount());
		assertNull(plans.get(1).description());
	}

	@Test
	void onlyTheConfiguredOffersAreProposedAndNoOtherPriceCanBeBought() {
		when(gateway.listPlans()).thenReturn(List.of(MONTHLY, YEARLY, OTHER));
		PlanCatalog catalog = new PlanCatalog(gateway, new MutableClock(), " price_month , price_year ");

		assertEquals(2, catalog.plans().size());
		assertTrue(catalog.find("price_month").isPresent());
		assertTrue(catalog.find("price_other").isEmpty());
	}

	@Test
	void aProductIdProposesAllTheActivePricesOfThatProduct() {
		when(gateway.listPlans()).thenReturn(List.of(MONTHLY, YEARLY, OTHER));
		PlanCatalog catalog = new PlanCatalog(gateway, new MutableClock(), "prod_pro");

		assertEquals(List.of("price_month", "price_year"), catalog.plans().stream().map(PlanResponse::priceId).toList());
		assertTrue(catalog.find("price_other").isEmpty());
	}

	@Test
	void withoutConfigurationOnlyMonthlyAndYearlyOffersAreProposed() {
		when(gateway.listPlans()).thenReturn(List.of(MONTHLY, YEARLY, OTHER, TWO_DAYS, QUARTERLY));

		assertEquals(3, new PlanCatalog(gateway, new MutableClock(), "").plans().size());
	}

	@Test
	void anOfferNamedInTheConfigurationIsProposedWhateverItsPeriodWithItsIntervalCount() {
		when(gateway.listPlans()).thenReturn(List.of(MONTHLY, YEARLY, TWO_DAYS, QUARTERLY));
		PlanCatalog catalog = new PlanCatalog(gateway, new MutableClock(), "price_test,price_quarter,price_year");

		List<PlanResponse> plans = catalog.plans();

		// Du plus court au plus long
		assertEquals(List.of("price_test", "price_quarter", "price_year"), plans.stream().map(PlanResponse::priceId).toList());
		assertEquals("day", plans.get(0).interval());
		assertEquals(2, plans.get(0).intervalCount());
		assertEquals(new BigDecimal("1.00"), plans.get(0).amount());
		assertTrue(catalog.find("price_test").isPresent());
		assertTrue(catalog.find("price_month").isEmpty());
	}

	@Test
	void stripeIsCalledOnceEveryFiveMinutesNotOnEveryDisplay() {
		when(gateway.listPlans()).thenReturn(List.of(MONTHLY));
		MutableClock clock = new MutableClock();
		PlanCatalog catalog = new PlanCatalog(gateway, clock, "");

		catalog.plans();
		clock.now = clock.now.plusSeconds(4 * 60);
		catalog.plans();
		verify(gateway, times(1)).listPlans();

		clock.now = clock.now.plusSeconds(2 * 60);
		catalog.plans();
		verify(gateway, times(2)).listPlans();
	}
}
