package com.beyond.bycontract.contract.domain.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Modalités d'un contrat qui s'affichent, se masquent ou changent de libellé selon son type. Le serveur est la référence :
 * le front les lit dans GET /contracts/types. La devise suit la valeur : masquée avec elle.
 */
public record ContractFieldRules(
		FieldRule value,
		FieldRule effectiveDate,
		FieldRule expirationDate,
		FieldRule noticePeriodDays,
		FieldRule autoRenew
) {

	/** Tout facultatif : type inconnu, « Autre », ou contrat sans type. */
	public static final ContractFieldRules ALL_OPTIONAL = new ContractFieldRules(
			FieldRule.optional(), FieldRule.optional(), FieldRule.optional(), FieldRule.optional(), FieldRule.optional());

	public static ContractFieldRules of(ContractType type) {
		return type == null ? ALL_OPTIONAL : type.getFieldRules();
	}

	/**
	 * Messages (en français, à afficher tels quels) des champs obligatoires qui manquent ; liste vide si tout est renseigné.
	 * Aucune règle n'est obligatoire pour la plupart des types : la liste est alors toujours vide.
	 */
	public List<String> missingRequired(boolean hasValue, boolean hasEffectiveDate, boolean hasExpirationDate, boolean hasNoticePeriod, boolean hasAutoRenew) {
		List<String> missing = new ArrayList<>();
		addIfMissing(missing, value, hasValue);
		addIfMissing(missing, effectiveDate, hasEffectiveDate);
		addIfMissing(missing, expirationDate, hasExpirationDate);
		addIfMissing(missing, noticePeriodDays, hasNoticePeriod);
		addIfMissing(missing, autoRenew, hasAutoRenew);
		return missing;
	}

	private static void addIfMissing(List<String> missing, FieldRule rule, boolean present) {
		if (rule.isRequired() && !present) {
			missing.add(rule.requiredMessage());
		}
	}
}
