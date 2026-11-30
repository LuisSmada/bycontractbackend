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
	LEASING("Leasing / LOA", ContractCategory.SUPPLIERS, true),
	SUPPLIER("Contrat fournisseur", ContractCategory.SUPPLIERS, true),

	// Partenaires
	NDA("Accord de confidentialité (NDA)", ContractCategory.PARTNERS, false),
	FREELANCE_SUBCONTRACT("Sous-traitance freelance", ContractCategory.PARTNERS, false),

	// Immobilier
	BAIL("Bail", ContractCategory.REAL_ESTATE, false),
	BAIL_COMMERCIAL("Bail commercial", ContractCategory.REAL_ESTATE, false),
	BAIL_PROFESSIONNEL("Bail professionnel", ContractCategory.REAL_ESTATE, false),

	// Travail : données personnelles, usage à valider juridiquement
	CDI("CDI", ContractCategory.EMPLOYMENT, false),
	CDD("CDD", ContractCategory.EMPLOYMENT, false),
	AVENANT("Avenant", ContractCategory.EMPLOYMENT, false),

	OTHER("Autre", ContractCategory.OTHER, false);

	private final String label;
	private final ContractCategory category;
	private final boolean typicallyRenewable;

	ContractType(String label, ContractCategory category, boolean typicallyRenewable) {
		this.label = label;
		this.category = category;
		this.typicallyRenewable = typicallyRenewable;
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
}
