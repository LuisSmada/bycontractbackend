package com.beyond.bycontract.user.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;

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
				null
		);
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

	public void activateSubscription(String idCustomer, String idSubscription) {
		if(idCustomer == null || idSubscription == null) {
			throw new IllegalArgumentException("Les identifiants Stripe sont requis pour activer l'abonnement.");
		}
		this.stripeIdCustomer = idCustomer;
		this.stripeIdSubscription = idSubscription;
		this.stripeSubscriptionStatus = "active";
	}

	public void updateSubscriptionStatus(String newStatus) {
		this.stripeSubscriptionStatus = newStatus;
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

	/**
	 * Un utilisateur ne peut créer ou modifier des données que s'il est abonné ou en essai valide.
	 * canceled, past_due, inactive (essai expiré), unpaid, incomplete... : lecture seule.
	 * "cancel_at_period_end" reste payé jusqu'à la fin de la période.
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
			default -> false;
		};
	}

	public boolean isTrialExpired() {
		return "trialing".equals(this.stripeSubscriptionStatus) && this.trialEndDate != null && this.trialEndDate.isBefore(LocalDateTime.now());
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
