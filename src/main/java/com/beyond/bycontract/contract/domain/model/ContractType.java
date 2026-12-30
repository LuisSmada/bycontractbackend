package com.beyond.bycontract.contract.domain.model;

public enum ContractType {
	// Clients
	SERVICE("Prestation de services", ContractCategory.CLIENTS, true),
	MAINTENANCE("Maintenance", ContractCategory.CLIENTS, true),

	// Abonnements et fournisseurs
	SUBSCRIPTION("Abonnement (SaaS, logiciel)", ContractCategory.SUPPLIERS, true),
	TELECOM("Télécom", ContractCategory.SUPPLIERS, true),
	INSURANCE("Assurance", ContractCategory.SUPPLIERS, true),
	RENTAL("Location", ContractCategory.SUPPLIERS, true),
	// Un leasing ne se reconduit pas tacitement
	LEASING("Leasing / LOA", ContractCategory.SUPPLIERS, true, new ContractFieldRules(
			FieldRule.optional(), FieldRule.optional(), FieldRule.optional(), FieldRule.optional(), FieldRule.hidden())),
	SUPPLIER("Contrat fournisseur", ContractCategory.SUPPLIERS, true),

	// Partenaires
	// Ni valeur, ni préavis, ni reconduction : seule la durée de la confidentialité compte
	NDA("Accord de confidentialité (NDA)", ContractCategory.PARTNERS, false, new ContractFieldRules(
			FieldRule.hidden(), FieldRule.optional(), FieldRule.optional("Fin de la confidentialité"), FieldRule.hidden(), FieldRule.hidden())),
	FREELANCE_SUBCONTRACT("Sous-traitance freelance", ContractCategory.PARTNERS, false),

	// Immobilier
	BAIL("Bail", ContractCategory.REAL_ESTATE, false, rent()),
	BAIL_COMMERCIAL("Bail commercial", ContractCategory.REAL_ESTATE, false, rent()),
	BAIL_PROFESSIONNEL("Bail professionnel", ContractCategory.REAL_ESTATE, false, rent()),

	// Travail : données personnelles, usage à valider juridiquement
	// Pas de date de fin ; le préavis reste facultatif (informatif : sans date de fin, il ne génère pas d'échéance)
	CDI("CDI", ContractCategory.EMPLOYMENT, false, new ContractFieldRules(
			FieldRule.optional("Rémunération annuelle brute"), FieldRule.optional("Date d'embauche"),
			FieldRule.hidden(), FieldRule.optional(), FieldRule.hidden())),
	// Date de fin obligatoire à l'envoi en signature ; ni préavis ni reconduction
	CDD("CDD", ContractCategory.EMPLOYMENT, false, new ContractFieldRules(
			FieldRule.optional("Rémunération annuelle brute"), FieldRule.optional("Date d'embauche"),
			FieldRule.required("Date de fin du CDD", "La date de fin du CDD est obligatoire."), FieldRule.hidden(), FieldRule.hidden())),
	// Avenant au contrat de travail ; les avenants d'un contrat signé sont gérés à part par le module d'avenants
	AVENANT("Avenant au contrat de travail", ContractCategory.EMPLOYMENT, false, new ContractFieldRules(
			FieldRule.optional(), FieldRule.optional(), FieldRule.optional(), FieldRule.hidden(), FieldRule.hidden())),

	OTHER("Autre", ContractCategory.OTHER, false);

	private final String label;
	private final ContractCategory category;
	private final boolean typicallyRenewable;
	private final ContractFieldRules fieldRules;

	ContractType(String label, ContractCategory category, boolean typicallyRenewable) {
		this(label, category, typicallyRenewable, ContractFieldRules.ALL_OPTIONAL);
	}

	ContractType(String label, ContractCategory category, boolean typicallyRenewable, ContractFieldRules fieldRules) {
		this.label = label;
		this.category = category;
		this.typicallyRenewable = typicallyRenewable;
		this.fieldRules = fieldRules;
	}

	private static ContractFieldRules rent() {
		return new ContractFieldRules(FieldRule.optional("Loyer"), FieldRule.optional(), FieldRule.optional(), FieldRule.optional(), FieldRule.optional());
	}

	public String getLabel() {
		return label;
	}

	public ContractCategory getCategory() {
		return category;
	}

	// Indication pour le front : ce type est généralement reconduit tacitement (préavis à suivre)
	public boolean isTypicallyRenewable() {
		return typicallyRenewable;
	}

	// Modalités affichées, masquées ou obligatoires pour ce type
	public ContractFieldRules getFieldRules() {
		return fieldRules;
	}
}
