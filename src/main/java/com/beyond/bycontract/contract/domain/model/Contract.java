package com.beyond.bycontract.contract.domain.model;

import com.beyond.bycontract.contract.domain.exception.ContractStateException;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Getter
@AllArgsConstructor
public class Contract {

	public static final int MAX_NOTICE_PERIOD_DAYS = 3650;
	public static final int MAX_RENEWAL_PERIOD_MONTHS = 120;

	private UUID id;
	private String name;
	private ContractType contractType;
	private ContractStatus contractStatus;
	private UUID idCompany;
	private UUID idParticularStakeholder;
	private UUID idAuthor;
	private UUID idTemplate;
	private LocalDate effectiveDate;
	// Conservée même avec autoRenew : sert alors de date de prochaine reconduction
	private LocalDate expirationDate;
	private Boolean autoRenew;
	//Montant du contract
	private BigDecimal value;
	// Devise de la valeur (et de tous les montants du contrat) ; jamais null
	private ContractCurrency currency;
	private ContractContent contractContent;
	private LocalDateTime createdAt;
	private LocalDateTime modifiedAt;
	private Integer version;
	private boolean archived;
	// Préavis en jours avant expirationDate
	private Integer noticePeriodDays;
	// Date de signature (déclarée à l'upload du PDF signé, ou date de fin de signature DocuSeal)
	private LocalDate signedAt;
	// Durée d'une reconduction tacite en mois (1 à 120) ; null sans reconduction automatique
	private Integer renewalPeriodMonths;
	// Date d'envoi de la lettre de non-reconduction : la reconduction tacite ne s'applique plus, le contrat prend fin à expirationDate
	private LocalDate nonRenewalNotifiedAt;
	// Fin annoncée par une lettre de résiliation envoyée : le contrat passe à TERMINATED le lendemain de cette date
	private LocalDate terminationDate;
	// Motif saisi par l'utilisateur lors de la résiliation (500 caractères au plus)
	private String terminationReason;

	private static void validateName(String name) {
		if (name == null || name.isBlank()) {
			throw new IllegalArgumentException("Le nom du contrat est obligatoire.");
		}
	}

	private static void validateValue(BigDecimal value) {
		if (value != null && value.signum() < 0) {
			throw new IllegalArgumentException("La valeur du contrat ne peut pas être négative.");
		}
	}

	private static void validateDates(LocalDate effectiveDate, LocalDate expirationDate) {
		if (effectiveDate != null && expirationDate != null && expirationDate.isBefore(effectiveDate)) {
			throw new IllegalArgumentException("La date d'expiration ne peut pas être antérieure à la date d'effet.");
		}
	}

	private static void validateRenewalPeriod(Boolean autoRenew, Integer renewalPeriodMonths) {
		if (renewalPeriodMonths == null) {
			return;
		}
		if (renewalPeriodMonths < 1 || renewalPeriodMonths > MAX_RENEWAL_PERIOD_MONTHS) {
			throw new IllegalArgumentException("La durée de reconduction doit être comprise entre 1 et " + MAX_RENEWAL_PERIOD_MONTHS + " mois.");
		}
		if (!Boolean.TRUE.equals(autoRenew)) {
			throw new IllegalArgumentException("La durée de reconduction n'est possible qu'avec la reconduction automatique.");
		}
	}

	private static void validateNoticePeriod(Integer noticePeriodDays) {
		if (noticePeriodDays != null && (noticePeriodDays < 0 || noticePeriodDays > MAX_NOTICE_PERIOD_DAYS)) {
			throw new IllegalArgumentException("Le préavis doit être compris entre 0 et " + MAX_NOTICE_PERIOD_DAYS + " jours.");
		}
	}

	private static void validateStakeholderXor(UUID idCompany, UUID idParticularStakeholder) {
		boolean hasCompany = idCompany != null;
		boolean hasParticular = idParticularStakeholder != null;
		if (hasCompany == hasParticular) {
			throw new IllegalArgumentException("Un contrat doit être associé soit à une entreprise, soit à un particulier (pas les deux, ni aucun).");
		}
	}

	private static void validateUserSettableStatus(ContractStatus status) {
		if (status == null || !status.isUserSettable()) {
			throw new IllegalArgumentException("Le statut " + status + " ne peut pas être défini manuellement.");
		}
	}

	public static Contract create(
			String name, ContractType contractType, ContractStatus contractStatus,
			UUID idCompany, UUID idParticularStakeholder,
			UUID idAuthor, UUID idTemplate, LocalDate effectiveDate,
			LocalDate expirationDate, Boolean autoRenew, Integer noticePeriodDays, Integer renewalPeriodMonths, BigDecimal value,
						ContractCurrency currency, JsonNode body, String plainText
	) {
					validateName(name);
		validateStakeholderXor(idCompany, idParticularStakeholder);
		validateUserSettableStatus(contractStatus);

		// Une valeur envoyée pour un champ masqué par le type est ignorée, sans erreur
		ContractFieldRules rules = ContractFieldRules.of(contractType);
		LocalDate finalEffectiveDate = rules.effectiveDate().isHidden() ? null : effectiveDate;
		LocalDate finalExpirationDate = rules.expirationDate().isHidden() ? null : expirationDate;
		Integer finalNoticePeriodDays = rules.noticePeriodDays().isHidden() ? null : noticePeriodDays;
		Boolean finalAutoRenew = rules.autoRenew().isHidden() ? Boolean.FALSE : autoRenew;
		Integer finalRenewalPeriodMonths = rules.autoRenew().isHidden() ? null : renewalPeriodMonths;
		BigDecimal finalValue = rules.value().isHidden() ? null : value;
		ContractCurrency finalCurrency = rules.value().isHidden() ? null : currency;

		validateDates(finalEffectiveDate, finalExpirationDate);
		validateNoticePeriod(finalNoticePeriodDays);
		validateRenewalPeriod(finalAutoRenew, finalRenewalPeriodMonths);
					validateValue(finalValue);

		if (contractStatus == ContractStatus.AWAITING_SIGNATURE) {
			assertRequiredFieldsFilled(rules, finalValue, finalEffectiveDate, finalExpirationDate, finalNoticePeriodDays, finalAutoRenew);
		}

		if (body == null && plainText == null) {
			throw new IllegalArgumentException("Cannot create a contract without text");
		}

		LocalDateTime now = LocalDateTime.now();

		return new Contract(
				null,
				name,
				contractType,
				contractStatus,
				idCompany,
				idParticularStakeholder,
				idAuthor,
				idTemplate,
				finalEffectiveDate,
				finalExpirationDate,
				finalAutoRenew,
				finalValue,
				finalCurrency != null ? finalCurrency : ContractCurrency.DEFAULT,
				new ContractContent(body, plainText, null, now),
				now,
				now,
				null,
				false,
				finalNoticePeriodDays,
				null,
				finalRenewalPeriodMonths,
				null,
				null,
				null
		);
	}

	// Champ masqué : la valeur envoyée est ignorée ; un changement de type remet à zéro (null, false ou devise par défaut) les champs devenus masqués
	private static <T> T resolve(FieldRule rule, boolean typeChanges, T incoming, T current, T cleared) {
		if (rule.isHidden()) {
			return typeChanges ? cleared : current;
		}
		return incoming != null ? incoming : current;
	}

	private static void assertRequiredFieldsFilled(ContractFieldRules rules, BigDecimal value, LocalDate effectiveDate, LocalDate expirationDate, Integer noticePeriodDays, Boolean autoRenew) {
		List<String> missing = rules.missingRequired(value != null, effectiveDate != null, expirationDate != null, noticePeriodDays != null, autoRenew != null);
		if (!missing.isEmpty()) {
			throw new IllegalArgumentException(String.join(" ", missing));
		}
	}

	/** Les champs obligatoires de ce type de contrat sont renseignés ; sinon 400 avec un message à afficher tel quel. */
	public void assertRequiredFieldsFilled() {
		assertRequiredFieldsFilled(ContractFieldRules.of(contractType), value, effectiveDate, expirationDate, noticePeriodDays, autoRenew);
	}

	public void assertEditable() {
		if (contractStatus.isLocked()) {
			throw new ContractStateException("Un contrat " + contractStatus + " ne peut plus être modifié.");
		}
		if (archived) {
			throw new ContractStateException("Un contrat archivé ne peut pas être modifié : désarchivez-le d'abord.");
		}
	}

	public void assertDeletable() {
		if (contractStatus.isLocked()) {
			throw new ContractStateException("Un contrat " + contractStatus + " ne peut pas être supprimé.");
		}
	}

	public void update(String newName, ContractType newContractType, ContractStatus newContractStatus, UUID newIdCompany, UUID newIdParticularStakeholder, LocalDate newEffectiveDate, LocalDate newExpirationDate, Boolean newAutoRenew, Integer newNoticePeriodDays, Integer newRenewalPeriodMonths, BigDecimal newValue, ContractCurrency newCurrency, JsonNode newBody, String newPlainText) {
		assertEditable();

		if (newIdCompany != null && newIdParticularStakeholder != null) {
			throw new IllegalArgumentException("Impossible d'associer à la fois une entreprise et un particulier.");
		}

		boolean statusChanges = newContractStatus != null && newContractStatus != this.contractStatus;
		if (statusChanges && !this.contractStatus.canBeChangedByUserTo(newContractStatus)) {
			throw new IllegalArgumentException("Le statut " + newContractStatus + " ne peut pas être défini manuellement.");
		}

		// Toutes les validations passent avant toute mutation
		ContractType finalType = newContractType != null ? newContractType : this.contractType;
		ContractFieldRules rules = ContractFieldRules.of(finalType);
		boolean typeChanges = newContractType != null && newContractType != this.contractType;

		// Une valeur envoyée pour un champ masqué est ignorée ; un changement de type remet à zéro les champs devenus masqués.
		// Sans changement de type, une valeur déjà stockée dans un champ masqué (contrat antérieur aux règles) est conservée.
		LocalDate finalEffectiveDate = resolve(rules.effectiveDate(), typeChanges, newEffectiveDate, this.effectiveDate, null);
		LocalDate finalExpirationDate = resolve(rules.expirationDate(), typeChanges, newExpirationDate, this.expirationDate, null);
		Integer finalNoticePeriodDays = resolve(rules.noticePeriodDays(), typeChanges, newNoticePeriodDays, this.noticePeriodDays, null);
		BigDecimal finalValue = resolve(rules.value(), typeChanges, newValue, this.value, null);
		ContractCurrency finalCurrency = resolve(rules.value(), typeChanges, newCurrency, this.currency, ContractCurrency.DEFAULT);
		Boolean finalAutoRenew = resolve(rules.autoRenew(), typeChanges, newAutoRenew, this.autoRenew, Boolean.FALSE);
		Integer incomingRenewalPeriodMonths = rules.autoRenew().isHidden() ? null : newRenewalPeriodMonths;
		Integer finalRenewalPeriodMonths = resolve(rules.autoRenew(), typeChanges, incomingRenewalPeriodMonths, this.renewalPeriodMonths, null);

		validateDates(finalEffectiveDate, finalExpirationDate);
		validateNoticePeriod(finalNoticePeriodDays);
		validateValue(finalValue);
		if (newName != null) {
			validateName(newName);
		}

		// Sans reconduction automatique, la durée de reconduction n'a plus de sens : on l'efface sauf si le client en envoie une (400)
		if (incomingRenewalPeriodMonths == null && !Boolean.TRUE.equals(finalAutoRenew)) {
			finalRenewalPeriodMonths = null;
		}
		validateRenewalPeriod(finalAutoRenew, finalRenewalPeriodMonths);

		// Les champs obligatoires du type sont exigés dès que le contrat est « prêt à signer », pas pour un brouillon
		ContractStatus finalStatus = statusChanges ? newContractStatus : this.contractStatus;
		if (finalStatus == ContractStatus.AWAITING_SIGNATURE) {
			assertRequiredFieldsFilled(rules, finalValue, finalEffectiveDate, finalExpirationDate, finalNoticePeriodDays, finalAutoRenew);
		}

		if (newName != null) {
			this.name = newName;
		}

		if (newContractType != null) {
			this.contractType = newContractType;
		}

		if (statusChanges) {
			this.contractStatus = newContractStatus;
		}

		// Bascule propre (XOR préservé)
		if (newIdCompany != null) {
			this.idCompany = newIdCompany;
			this.idParticularStakeholder = null;
		} else if (newIdParticularStakeholder != null) {
			this.idParticularStakeholder = newIdParticularStakeholder;
			this.idCompany = null;
		}

		this.effectiveDate = finalEffectiveDate;
		this.expirationDate = finalExpirationDate;
		this.autoRenew = finalAutoRenew;
		this.noticePeriodDays = finalNoticePeriodDays;
		this.renewalPeriodMonths = finalRenewalPeriodMonths;
		this.value = finalValue;
		this.currency = finalCurrency;

		if (newBody != null || newPlainText != null) {
			if (newBody != null) {
				this.contractContent.setBody(newBody);
			}
			if (newPlainText != null) {
				this.contractContent.setPlainText(newPlainText);
			}
			this.contractContent.setModifiedAt(LocalDateTime.now());
		}

		this.modifiedAt = LocalDateTime.now();
	}

	// L'archivage est la seule opération autorisée sur un contrat verrouillé
	public void changeArchived(boolean archive) {
		if (archive == this.archived) {
			return;
		}

		if (archive && !canBeArchived()) {
			throw new ContractStateException("Un contrat " + contractStatus + " ne peut pas être archivé.");
		}
		if (!archive && contractStatus == ContractStatus.EXPIRED) {
			throw new ContractStateException("Un contrat expiré ne peut pas être désarchivé.");
		}
		if (!archive && contractStatus == ContractStatus.TERMINATED) {
			throw new ContractStateException("Un contrat résilié ne peut pas être désarchivé.");
		}

		this.archived = archive;
		this.modifiedAt = LocalDateTime.now();
	}

	// Terminés (EXPIRED, TERMINATED) ou brouillon abandonné
	public boolean canBeArchived() {
		return contractStatus == ContractStatus.EXPIRED
				|| contractStatus == ContractStatus.TERMINATED
				|| contractStatus == ContractStatus.DRAFT;
	}

	public void assertCanBeSigned() {
		if (contractStatus != ContractStatus.AWAITING_SIGNATURE) {
			throw new ContractStateException("Seul un contrat en attente de signature (AWAITING_SIGNATURE) peut être signé.");
		}
	}

	// Envoi en signature : seule une version finale (« Prêt à signer ») peut être envoyée
	public void assertCanRequestSignature() {
		if (archived) {
			throw new ContractStateException("Un contrat archivé ne peut pas être envoyé en signature.");
		}
		if (contractStatus == ContractStatus.DRAFT) {
			throw new ContractStateException("Enregistrez d'abord le contrat comme version finale (Prêt à signer) avant de l'envoyer en signature.");
		}
		if (contractStatus != ContractStatus.AWAITING_SIGNATURE) {
			throw new ContractStateException("Un contrat " + contractStatus + " ne peut pas être envoyé en signature.");
		}
		// Les champs obligatoires du type (par exemple la date de fin d'un CDD) sont exigés avant l'envoi en signature
		assertRequiredFieldsFilled();
	}

	// Ne peut pas être dans le futur : on ne signe pas "demain"
	public static void validateSignedAt(LocalDate signedAt, LocalDate today) {
		if (signedAt != null && signedAt.isAfter(today)) {
			throw new IllegalArgumentException("La date de signature ne peut pas être dans le futur.");
		}
	}

	public void markAsSigned(String s3Key, LocalDate today) {
		markAsSigned(s3Key, null, today);
	}

	/**
	 * @param signedAt date de signature déclarée (aujourd'hui si absente)
	 * @param today    la signature est immédiatement effective (ACTIVE) si la date d'effet est atteinte aujourd'hui
	 */
	public void markAsSigned(String s3Key, LocalDate signedAt, LocalDate today) {
		assertCanBeSigned();
		validateSignedAt(signedAt, today);

		if (s3Key == null || s3Key.isBlank()) {
			throw new IllegalStateException("The key of s3 should not be null");
		}

		boolean alreadyEffective = effectiveDate == null || !effectiveDate.isAfter(today);
		this.contractStatus = alreadyEffective ? ContractStatus.ACTIVE : ContractStatus.SIGNED;
		this.signedAt = signedAt != null ? signedAt : today;
		this.modifiedAt = LocalDateTime.now();

		this.contractContent.setSignedPdfKey(s3Key);
		this.contractContent.setModifiedAt(this.modifiedAt);
	}

	// Un avenant ne s'applique qu'à un contrat en vigueur (signé ou actif) et non archivé
	public void assertAmendable() {
		if (archived) {
			throw new ContractStateException("Un contrat archivé ne peut pas recevoir d'avenant.");
		}
		if (contractStatus != ContractStatus.SIGNED && contractStatus != ContractStatus.ACTIVE) {
			throw new ContractStateException("Seul un contrat signé ou actif peut recevoir un avenant.");
		}
	}

	public ContractTerms currentTerms() {
		return new ContractTerms(expirationDate, value, noticePeriodDays, autoRenew, renewalPeriodMonths);
	}

	// Vérifie qu'une modification de conditions est cohérente avec le contrat, sans rien changer (400 sinon)
	public void validateAmendedTerms(ContractTerms changes) {
		resolveAmendedTerms(changes);
	}

	/**
	 * Applique les conditions d'un avenant signé. Comme la reconduction tacite, c'est une opération du serveur :
	 * le verrouillage des contrats signés ne s'applique pas. Retourne les conditions d'avant.
	 */
	public ContractTerms applyAmendedTerms(ContractTerms changes) {
		assertAmendable();
		ContractTerms before = currentTerms();
		ContractTerms after = resolveAmendedTerms(changes);

		this.expirationDate = after.expirationDate();
		this.value = after.value();
		this.noticePeriodDays = after.noticePeriodDays();
		this.autoRenew = after.autoRenew();
		this.renewalPeriodMonths = after.renewalPeriodMonths();
		// Une nouvelle date de fin ouvre un nouveau cycle : la non-reconduction annoncée pour l'ancien ne vaut plus
		if (!java.util.Objects.equals(before.expirationDate(), after.expirationDate())) {
			this.nonRenewalNotifiedAt = null;
		}
		this.modifiedAt = LocalDateTime.now();
		return before;
	}

	/**
	 * Lettre de non-reconduction envoyée dans les délais : plus de reconduction tacite, le contrat expire à sa date de fin.
	 * Opération du serveur : le verrouillage des contrats signés ne s'applique pas.
	 */
	public void markNonRenewalNotified(LocalDate sentAt) {
		assertInForce("notifier une non-reconduction");
		this.nonRenewalNotifiedAt = sentAt;
		this.modifiedAt = LocalDateTime.now();
	}

	/** Lettre de résiliation envoyée dans les délais : le contrat prendra fin à cette date. */
	public void scheduleTermination(LocalDate endDate) {
		assertInForce("programmer une résiliation");
		this.terminationDate = endDate;
		this.modifiedAt = LocalDateTime.now();
	}

	// Confirmer l'envoi d'une lettre n'a de sens que pour un contrat en vigueur
	public void assertCanReceiveLetterEffects() {
		assertInForce("faire l'objet d'une lettre de non-reconduction ou de résiliation envoyée");
	}

	private void assertInForce(String action) {
		if (archived || (contractStatus != ContractStatus.SIGNED && contractStatus != ContractStatus.ACTIVE)) {
			throw new ContractStateException("Seul un contrat signé ou actif et non archivé peut " + action + ".");
		}
	}

	// Mêmes règles que update() : toutes les validations passent avant toute mutation
	private ContractTerms resolveAmendedTerms(ContractTerms changes) {
		LocalDate finalExpiration = changes.expirationDate() != null ? changes.expirationDate() : this.expirationDate;
		validateDates(this.effectiveDate, finalExpiration);
		validateNoticePeriod(changes.noticePeriodDays());
		validateValue(changes.value());

		Boolean finalAutoRenew = changes.autoRenew() != null ? changes.autoRenew() : this.autoRenew;
		Integer finalRenewal = changes.renewalPeriodMonths() != null ? changes.renewalPeriodMonths() : this.renewalPeriodMonths;
		// Sans reconduction automatique, la durée de reconduction n'a plus de sens
		if (changes.renewalPeriodMonths() == null && !Boolean.TRUE.equals(finalAutoRenew)) {
			finalRenewal = null;
		}
		validateRenewalPeriod(finalAutoRenew, finalRenewal);

		return new ContractTerms(
				finalExpiration,
				changes.value() != null ? changes.value() : this.value,
				changes.noticePeriodDays() != null ? changes.noticePeriodDays() : this.noticePeriodDays,
				finalAutoRenew,
				finalRenewal
		);
	}

	public static final int MAX_TERMINATION_REASON_LENGTH = 500;

	/**
	 * Mise à fin du contrat par l'utilisateur. Sans date, ou avec une date passée ou du jour, le contrat est résilié tout de suite
	 * et archivé. Avec une date future, la fin est seulement programmée : le contrat reste en vigueur et la tâche quotidienne le
	 * résilie le lendemain de cette date.
	 *
	 * @return true si le contrat est résilié maintenant, false si la fin est programmée
	 */
	public boolean terminate(LocalDate today, LocalDate requestedEndDate, String reason) {
		if (contractStatus != ContractStatus.SIGNED && contractStatus != ContractStatus.ACTIVE) {
			throw new ContractStateException("Seul un contrat signé ou actif peut être résilié.");
		}
		if (requestedEndDate != null && effectiveDate != null && requestedEndDate.isBefore(effectiveDate)) {
			throw new IllegalArgumentException("La date de fin ne peut pas être antérieure à la date d'effet.");
		}
		String cleanReason = reason == null || reason.isBlank() ? null : reason.trim();
		if (cleanReason != null && cleanReason.length() > MAX_TERMINATION_REASON_LENGTH) {
			throw new IllegalArgumentException("Le motif ne peut pas dépasser " + MAX_TERMINATION_REASON_LENGTH + " caractères.");
		}

		this.terminationReason = cleanReason;
		this.modifiedAt = LocalDateTime.now();

		if (requestedEndDate != null && requestedEndDate.isAfter(today)) {
			this.terminationDate = requestedEndDate;
			return false;
		}

		this.contractStatus = ContractStatus.TERMINATED;
		this.archived = true;
		if (requestedEndDate != null) {
			this.terminationDate = requestedEndDate;
		} else if (this.terminationDate == null || this.terminationDate.isAfter(today)) {
			// Une fin déjà annoncée plus tôt par une lettre est conservée ; sinon le contrat s'arrête aujourd'hui
			this.terminationDate = today;
		}
		return true;
	}

	/** Annule une fin programmée : tant que la date de fin n'est pas dépassée, le contrat reste en vigueur. */
	public void cancelScheduledTermination(LocalDate today) {
		assertInForce("annuler une fin programmée");
		if (terminationDate == null || terminationDate.isBefore(today)) {
			throw new ContractStateException("Ce contrat n'a pas de fin programmée à annuler.");
		}
		this.terminationDate = null;
		this.terminationReason = null;
		this.modifiedAt = LocalDateTime.now();
	}
}
