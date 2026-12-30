package com.beyond.bycontract.user.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Getter
@Builder
@AllArgsConstructor
public class User {
	private UUID id;
	private String firstName;
	private String lastName;
	private String email;
	private String password;
	private UserRole role;
	private LocalDateTime createdAt;
	private LocalDateTime modifiedAt;
	private String stripeIdCustomer;
	private String stripeIdSubscription;
	private String stripeSubscriptionStatus;
	private LocalDateTime trialEndDate;
	private String cardBrand;
	private String cardLast4;
	private String planName;
	private Double planPrice;
	private Long currentPeriodEnd;
	private LocalDateTime termsAcceptedAt;
	private String termsVersion;
	private Boolean emailNotifications;
	private String calendarTokenHash;
	// Récapitulatif du lundi ; null = activé
	private Boolean weeklyDigest;
	// Jours avant l'échéance où un rappel est envoyé, séparés par des virgules ("60,30,14,7,1,0") ; null = valeurs par défaut, vide = aucun
	private String reminderOffsets;
	// Visite guidée : null = PENDING (jamais terminée ni quittée)
	private OnboardingTourStatus onboardingTourStatus;
	// Date de la dernière mise à jour vers COMPLETED ou SKIPPED
	private LocalDateTime onboardingTourAt;
	// Dernière étape affichée (1 à ONBOARDING_TOUR_STEPS)
	private Integer onboardingTourLastStep;

	public static final int ONBOARDING_TOUR_STEPS = 6;
	public static final List<Integer> DEFAULT_REMINDER_OFFSETS = List.of(60, 30, 14, 7, 1, 0);
	public static final Set<Integer> ALLOWED_REMINDER_OFFSETS = Set.of(90, 60, 30, 14, 7, 3, 1, 0);

	public User() {
	}

	//THE ID AND ROLE ARE NULL BECAUSE THE GENERATION OF THE ID IS HANDLED BY THE DATABASE
	public static User create(String firstName, String lastName, String email, String password) {
		return new User(
				null,
				firstName,
				lastName,
				email,
				password,
				UserRole.USER,
				LocalDateTime.now(),
				LocalDateTime.now(),
				null,
				null,
				"trialing",
				LocalDateTime.now().plusDays(30),
				null,
				null,
				null,
				null,
				null,
				null,
				null,
				true,
				null,
				null,
				null,
				OnboardingTourStatus.PENDING,
				null,
				null
		);
	}

	public OnboardingTourStatus onboardingTourStatus() {
		return onboardingTourStatus == null ? OnboardingTourStatus.PENDING : onboardingTourStatus;
	}

	/**
	 * Termine ou quitte la visite guidée. Idempotent : la dernière valeur envoyée l'emporte (relancer puis terminer à nouveau
	 * est permis), et une étape absente efface l'ancienne. Tout est validé avant de modifier quoi que ce soit.
	 *
	 * @param status COMPLETED ou SKIPPED (PENDING ne peut pas être posé par l'utilisateur)
	 */
	public void finishOnboardingTour(String status, Integer lastStep, LocalDateTime now) {
		OnboardingTourStatus parsed = null;
		for (OnboardingTourStatus candidate : new OnboardingTourStatus[]{OnboardingTourStatus.COMPLETED, OnboardingTourStatus.SKIPPED}) {
			if (candidate.name().equals(status)) {
				parsed = candidate;
			}
		}
		if (parsed == null) {
			throw new IllegalArgumentException("Le statut de la visite guidée doit être COMPLETED ou SKIPPED.");
		}
		if (lastStep != null && (lastStep < 1 || lastStep > ONBOARDING_TOUR_STEPS)) {
			throw new IllegalArgumentException("L'étape de la visite guidée doit être comprise entre 1 et " + ONBOARDING_TOUR_STEPS + ".");
		}

		this.onboardingTourStatus = parsed;
		this.onboardingTourLastStep = lastStep;
		this.onboardingTourAt = now;
	}

	public boolean wantsWeeklyDigest() {
		return !Boolean.FALSE.equals(weeklyDigest);
	}

	// null = valeurs par défaut ; vide = aucun jour (autorisé seulement quand les e-mails sont désactivés)
	public List<Integer> reminderOffsetsDays() {
		if (reminderOffsets == null) {
			return DEFAULT_REMINDER_OFFSETS;
		}
		if (reminderOffsets.isBlank()) {
			return List.of();
		}
		return Arrays.stream(reminderOffsets.split(",")).map(String::trim).filter(part -> !part.isEmpty()).map(Integer::valueOf).toList();
	}

	/**
	 * Préférences de notification ; null = inchangé. Les jours de rappel doivent faire partie des valeurs autorisées
	 * (90, 60, 30, 14, 7, 3, 1, 0), sans doublon ; ils sont triés du plus lointain au plus proche. Quand les e-mails sont
	 * activés, au moins un jour de rappel est obligatoire. Tout est validé avant de modifier quoi que ce soit.
	 */
	public void updateNotificationPreferences(Boolean newEmailNotifications, Boolean newWeeklyDigest, List<Integer> newReminderOffsets) {
		List<Integer> sortedOffsets = null;
		if (newReminderOffsets != null) {
			for (Integer offset : newReminderOffsets) {
				if (offset == null || !ALLOWED_REMINDER_OFFSETS.contains(offset)) {
					throw new IllegalArgumentException("Jour de rappel non autorisé : " + offset + " (valeurs possibles : 90, 60, 30, 14, 7, 3, 1, 0).");
				}
			}
			if (newReminderOffsets.stream().distinct().count() != newReminderOffsets.size()) {
				throw new IllegalArgumentException("Chaque jour de rappel ne peut être indiqué qu'une fois.");
			}
			sortedOffsets = newReminderOffsets.stream().sorted(Comparator.reverseOrder()).toList();
		}

		boolean finalEmailNotifications = newEmailNotifications != null ? newEmailNotifications : wantsEmailNotifications();
		List<Integer> finalOffsets = sortedOffsets != null ? sortedOffsets : reminderOffsetsDays();
		if (finalEmailNotifications && finalOffsets.isEmpty()) {
			throw new IllegalArgumentException("Choisissez au moins un jour de rappel, ou désactivez les e-mails.");
		}

		if (sortedOffsets != null) {
			this.reminderOffsets = sortedOffsets.stream().map(String::valueOf).collect(Collectors.joining(","));
		}
		if (newEmailNotifications != null) {
			this.emailNotifications = newEmailNotifications;
		}
		if (newWeeklyDigest != null) {
			this.weeklyDigest = newWeeklyDigest;
		}
	}

	// Seul le hash du jeton du flux calendrier est conservé ; null = flux désactivé
	public void setCalendarTokenHash(String hash) {
		this.calendarTokenHash = hash;
	}

	// Preuve du consentement : date et version des CGU / de la politique de confidentialité acceptées
	public void acceptTerms(String version, LocalDateTime acceptedAt) {
		this.termsVersion = version;
		this.termsAcceptedAt = acceptedAt;
	}

	public boolean hasAcceptedTerms(String currentVersion) {
		return termsAcceptedAt != null && currentVersion != null && currentVersion.equals(termsVersion);
	}

	public void updateUser(String newFirstName, String newLastName, String newEmail, Boolean newEmailNotifications) {
		if(newFirstName != null && !newFirstName.trim().isEmpty()) {
			this.firstName = newFirstName;
		}
		if(newLastName != null && !newLastName.trim().isEmpty()) {
			this.lastName = newLastName;
		}
		if(newEmail != null && !newEmail.trim().isEmpty()) {
			this.email = newEmail;
		}
		if(newEmailNotifications != null) {
			this.emailNotifications = newEmailNotifications;
		}
	}

	// Les comptes existants (valeur nulle) reçoivent les emails tant qu'ils ne les ont pas désactivés
	public boolean wantsEmailNotifications() {
		return !Boolean.FALSE.equals(emailNotifications);
	}

	public void changePassword(String newPassword) {
		if(!newPassword.trim().isEmpty()) {
			this.password = newPassword;
		}
	}

	public void updateSubscriptionStatus(String newStatus) {
		this.stripeSubscriptionStatus = newStatus;
		// L'abonnement payant met fin à l'essai : il n'y a plus de date de fin d'essai à afficher
		if ("active".equals(newStatus) || "cancel_at_period_end".equals(newStatus)) {
			this.trialEndDate = null;
		}
	}

	/**
	 * Une tentative d'abonnement a échoué ou expiré (3D Secure abandonné, abonnement différé résilié) : le compte retrouve l'état
	 * d'avant, avec son essai s'il court encore.
	 */
	public void abandonSubscriptionAttempt() {
		this.stripeIdSubscription = null;
		this.stripeSubscriptionStatus = this.trialEndDate != null && this.trialEndDate.isAfter(LocalDateTime.now()) ? "trialing" : "inactive";
		removePlanData();
	}

	public void updateIdSubscription(String idSubscription) {
		this.stripeIdSubscription = idSubscription;
	}

	public void updateIdCustomer(String idCustomer) {
		this.stripeIdCustomer = idCustomer;
	}

	public void cancelSubscription() {
		this.stripeSubscriptionStatus = "canceled";
		this.stripeIdSubscription = null;
	}

	public void markPaymentFailed() {
		this.stripeSubscriptionStatus = "past_due";
	}

	public boolean hasActiveSubscription() {
		return canWrite();
	}

	/** Abonnement payant en cours (ou SUPER_ADMIN) : par opposition à l'essai, il retire le filigrane des documents envoyés en signature. */
	public boolean hasPaidSubscription() {
		return this.role == UserRole.SUPER_ADMIN
				|| "active".equals(this.stripeSubscriptionStatus)
				|| "cancel_at_period_end".equals(this.stripeSubscriptionStatus);
	}

	/**
	 * Un utilisateur ne peut créer ou modifier des données que s'il est abonné ou en essai valide.
	 * canceled, past_due, inactive (essai expiré), unpaid... : lecture seule.
	 * "cancel_at_period_end" reste payé jusqu'à la fin de la période.
	 * "incomplete" (3D Secure en attente) : l'essai, s'il court encore, garde son accès tant que le paiement n'est pas confirmé.
	 */
	public boolean canWrite() {
		if (this.role == UserRole.SUPER_ADMIN) {
			return true; // Le SUPER_ADMIN a toujours accès
		}
		if (this.stripeSubscriptionStatus == null) {
			return false;
		}
		return switch (this.stripeSubscriptionStatus) {
			case "active", "cancel_at_period_end" -> true;
			case "trialing" -> !isTrialExpired();
			case "incomplete" -> this.trialEndDate != null && this.trialEndDate.isAfter(LocalDateTime.now());
			default -> false;
		};
	}

	public boolean hasStripeSubscription() {
		return this.stripeIdSubscription != null && !this.stripeIdSubscription.isBlank();
	}

	// Un essai déjà abonné (le prélèvement est programmé) est piloté par Stripe : il passe à "active" ou "past_due" à son terme
	public boolean isTrialExpired() {
		return "trialing".equals(this.stripeSubscriptionStatus) && !hasStripeSubscription()
				&& this.trialEndDate != null && this.trialEndDate.isBefore(LocalDateTime.now());
	}

	public void expireTrial() {
		if(isTrialExpired()) {
			this.stripeSubscriptionStatus = "inactive";
		}
	}

	public void setCardData(String cardBrand, String cardLast4) {
		this.cardBrand = cardBrand;
		this.cardLast4 = cardLast4;
	}

	public void removeCardData() {
		this.cardBrand = null;
		this.cardLast4 = null;
	}

	public void setPlanData(String planName, Double planPrice, Long currentPeriodEnd) {
		this.planName = planName;
		this.planPrice = planPrice;
		this.currentPeriodEnd = currentPeriodEnd;
	}

	public void removePlanData() {
		this.planName = null;
		this.planPrice = null;
	}

	public void updatePeriodEnd(Long periodEnd) {
		this.currentPeriodEnd = periodEnd;
	}

	@Override
	public String toString() {
		// Jamais de données personnelles ni de hash de mot de passe dans les logs
		return "User{id=" + id + '}';
	}
}
