package com.beyond.bycontract.shared.utils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.NumberFormat;
import java.util.Locale;

public final class EuroFormat {

	private EuroFormat() {
	}

	// Ex. « 12 000 € » ; espaces insécables pour que le montant ne soit jamais coupé en fin de ligne
	public static String format(BigDecimal amount) {
		NumberFormat format = NumberFormat.getIntegerInstance(Locale.FRANCE);
		format.setRoundingMode(RoundingMode.HALF_UP);
		return format.format(amount).replace('\u202f', '\u00a0') + "\u00a0€";
	}
}
