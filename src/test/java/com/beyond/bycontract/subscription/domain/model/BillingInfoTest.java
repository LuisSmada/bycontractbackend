package com.beyond.bycontract.subscription.domain.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class BillingInfoTest {

	private static BillingInfo valid(String country, String postalCode) {
		return BillingInfo.validated("ACME SAS", "compta@acme.fr", "12 rue de la Paix", null, "Paris", postalCode, country);
	}

	@Test
	void theEmptyStateHasNoAddressAndTheAccountEmail() {
		BillingInfo empty = BillingInfo.empty("ada@test.com");

		assertEquals(new BillingInfo("", "ada@test.com", "", null, "", "", "FR"), empty);
	}

	@Test
	void aValidEntryIsTrimmedAndNormalised() {
		BillingInfo info = BillingInfo.validated("  ACME SAS ", " compta@acme.fr ", " 12 rue de la Paix ", "   ", " Paris ", " 75002 ", " fr ");

		assertEquals("ACME SAS", info.name());
		assertEquals("compta@acme.fr", info.email());
		assertEquals("12 rue de la Paix", info.line1());
		assertNull(info.line2());
		assertEquals("Paris", info.city());
		assertEquals("75002", info.postalCode());
		assertEquals("FR", info.country());
	}

	@ParameterizedTest
	@CsvSource({
			"FR,75002", "BE,1000", "CH,8001", "LU,1009", "ES,28013", "US,10001", "US,10001-1234",
			"CA,K1A 0B1", "CA,k1a0b1", "GB,SW1A 1AA", "GB,sw1a1aa", "GB,M1 1AE"
	})
	void postalCodesOfTheProposedCountriesAreAccepted(String country, String postalCode) {
		assertDoesNotThrow(() -> valid(country, postalCode));
	}

	@ParameterizedTest
	@CsvSource({"FR,7500", "FR,750021", "FR,ABCDE", "BE,10000", "CH,80010", "ES,2801", "US,1000", "CA,12345", "GB,12345"})
	void aPostalCodeThatDoesNotMatchTheCountryIsRefused(String country, String postalCode) {
		IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () -> valid(country, postalCode));

		assertEquals("Le code postal n'est pas valide pour le pays " + country + ".", error.getMessage());
	}

	@Test
	void aCountryOutsideTheProposedListIsRefused() {
		IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () -> valid("DE", "10115"));

		assertEquals("Ce pays n'est pas accepté. Pays disponibles : FR, BE, CH, LU, CA, ES, GB, US.", error.getMessage());
	}

	@Test
	void everyMissingFieldIsReportedAtOnceInFrench() {
		IllegalArgumentException error = assertThrows(IllegalArgumentException.class,
				() -> BillingInfo.validated(" ", null, "", null, "", "", null));

		assertEquals("Le nom ou la raison sociale est requis. L'e-mail de facturation est requis. L'adresse est requise. "
				+ "La ville est requise. Le pays est requis. Le code postal est requis.", error.getMessage());
	}

	@Test
	void lengthsAndEmailFormatAreChecked() {
		IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () -> BillingInfo.validated(
				"n".repeat(201), "pas-un-email", "a".repeat(201), "b".repeat(201), "c".repeat(101), "75002", "FR"));

		assertEquals("Le nom ou la raison sociale ne peut pas dépasser 200 caractères. L'e-mail de facturation n'est pas valide. "
				+ "L'adresse ne peut pas dépasser 200 caractères. Le complément d'adresse ne peut pas dépasser 200 caractères. "
				+ "La ville ne peut pas dépasser 100 caractères.", error.getMessage());
		assertDoesNotThrow(() -> BillingInfo.validated("n".repeat(200), "a@b.fr", "a".repeat(200), "b".repeat(200), "c".repeat(100), "75002", "FR"));
	}
}
