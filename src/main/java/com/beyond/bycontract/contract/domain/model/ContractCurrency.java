package com.beyond.bycontract.contract.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/** Devises acceptées pour la valeur d'un contrat. Les montants de devises différentes ne s'additionnent jamais. */
public enum ContractCurrency {
	EUR("€"),
	GBP("£"),
	USD("$US"),
	CAD("$CA"),
	AUD("$AU"),
	CHF("CHF");

	public static final ContractCurrency DEFAULT = EUR;

	private final String symbol;

	ContractCurrency(String symbol) {
		this.symbol = symbol;
	}

	/** Code ISO 4217 (insensible à la casse) ; une valeur absente donne la devise par défaut. */
	public static ContractCurrency parse(String code) {
		if (code == null) {
			return DEFAULT;
		}
		String normalized = code.trim().toUpperCase(Locale.ROOT);
		return Arrays.stream(values())
				.filter(currency -> currency.name().equals(normalized))
				.findFirst()
				.orElseThrow(() -> new IllegalArgumentException("Devise inconnue : choisissez parmi "
						+ Arrays.stream(values()).map(Enum::name).collect(Collectors.joining(", ")) + "."));
	}

	// Ex. « 12 000 € » ; espaces insécables pour que le montant ne soit jamais coupé en fin de ligne
	public String format(BigDecimal amount) {
		NumberFormat format = NumberFormat.getIntegerInstance(Locale.FRANCE);
		format.setRoundingMode(RoundingMode.HALF_UP);
		return format.format(amount).replace('\u202f', '\u00a0') + "\u00a0" + symbol;
	}
}
