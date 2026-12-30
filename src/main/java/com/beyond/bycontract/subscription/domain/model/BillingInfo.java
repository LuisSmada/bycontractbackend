package com.beyond.bycontract.subscription.domain.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Informations de facturation d'un client : le nom, l'e-mail et l'adresse figurent sur les factures. */
public record BillingInfo(String name, String email, String line1, String line2, String city, String postalCode, String country) {

	public static final String DEFAULT_COUNTRY = "FR";

	private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

	// Pays proposés par le front, avec la forme attendue du code postal
	private static final Map<String, Pattern> POSTAL_CODES = Map.of(
			"FR", Pattern.compile("^\\d{5}$"),
			"BE", Pattern.compile("^\\d{4}$"),
			"CH", Pattern.compile("^\\d{4}$"),
			"LU", Pattern.compile("^\\d{4}$"),
			"CA", Pattern.compile("^[A-Z]\\d[A-Z] ?\\d[A-Z]\\d$"),
			"ES", Pattern.compile("^\\d{5}$"),
			"GB", Pattern.compile("^[A-Z]{1,2}\\d[A-Z\\d]? ?\\d[A-Z]{2}$"),
			"US", Pattern.compile("^\\d{5}(-\\d{4})?$")
	);

	/** Aucune information renseignée : adresse vide, e-mail du compte. */
	public static BillingInfo empty(String accountEmail) {
		return new BillingInfo("", accountEmail == null ? "" : accountEmail, "", null, "", "", DEFAULT_COUNTRY);
	}

	/**
	 * Valide une saisie de l'utilisateur et la normalise (espaces, majuscules). Tous les problèmes sont signalés d'un coup,
	 * en français, pour être affichés tels quels.
	 *
	 * @throws IllegalArgumentException si une règle n'est pas respectée
	 */
	public static BillingInfo validated(String name, String email, String line1, String line2, String city, String postalCode, String country) {
		List<String> errors = new ArrayList<>();

		String cleanName = trim(name);
		if (cleanName.isEmpty()) {
			errors.add("Le nom ou la raison sociale est requis.");
		} else if (cleanName.length() > 200) {
			errors.add("Le nom ou la raison sociale ne peut pas dépasser 200 caractères.");
		}

		String cleanEmail = trim(email);
		if (cleanEmail.isEmpty()) {
			errors.add("L'e-mail de facturation est requis.");
		} else if (cleanEmail.length() > 254 || !EMAIL.matcher(cleanEmail).matches()) {
			errors.add("L'e-mail de facturation n'est pas valide.");
		}

		String cleanLine1 = trim(line1);
		if (cleanLine1.isEmpty()) {
			errors.add("L'adresse est requise.");
		} else if (cleanLine1.length() > 200) {
			errors.add("L'adresse ne peut pas dépasser 200 caractères.");
		}

		String cleanLine2 = trim(line2);
		if (cleanLine2.length() > 200) {
			errors.add("Le complément d'adresse ne peut pas dépasser 200 caractères.");
		}

		String cleanCity = trim(city);
		if (cleanCity.isEmpty()) {
			errors.add("La ville est requise.");
		} else if (cleanCity.length() > 100) {
			errors.add("La ville ne peut pas dépasser 100 caractères.");
		}

		String cleanCountry = trim(country).toUpperCase();
		String cleanPostalCode = trim(postalCode).toUpperCase();
		if (cleanCountry.isEmpty()) {
			errors.add("Le pays est requis.");
		} else if (!POSTAL_CODES.containsKey(cleanCountry)) {
			errors.add("Ce pays n'est pas accepté. Pays disponibles : FR, BE, CH, LU, CA, ES, GB, US.");
		}
		if (cleanPostalCode.isEmpty()) {
			errors.add("Le code postal est requis.");
		} else if (POSTAL_CODES.containsKey(cleanCountry) && !POSTAL_CODES.get(cleanCountry).matcher(cleanPostalCode).matches()) {
			errors.add("Le code postal n'est pas valide pour le pays " + cleanCountry + ".");
		}

		if (!errors.isEmpty()) {
			throw new IllegalArgumentException(String.join(" ", errors));
		}
		return new BillingInfo(cleanName, cleanEmail, cleanLine1, cleanLine2.isEmpty() ? null : cleanLine2, cleanCity, cleanPostalCode, cleanCountry);
	}

	/** Nom et adresse complets : sans eux, la première facture ne peut pas sortir. */
	public boolean isComplete() {
		return !trim(name).isEmpty() && !trim(line1).isEmpty() && !trim(city).isEmpty() && !trim(postalCode).isEmpty() && !trim(country).isEmpty();
	}

	private static String trim(String value) {
		return value == null ? "" : value.trim();
	}
}
