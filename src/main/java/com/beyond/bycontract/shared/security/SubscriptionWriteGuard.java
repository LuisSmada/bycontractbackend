package com.beyond.bycontract.shared.security;

import com.beyond.bycontract.shared.utils.CustomUserDetails;
import com.beyond.bycontract.subscription.domain.exception.SubscriptionRequiredException;
import com.beyond.bycontract.user.domain.model.User;
import com.beyond.bycontract.user.domain.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Optional;
import java.util.Set;

/**
 * Applique la lecture seule côté serveur : sans abonnement actif (ou essai valide), toute requête qui crée, modifie
 * ou supprime est refusée en 403 avec le code SUBSCRIPTION_READ_ONLY. Les lectures (GET) restent possibles.
 * Ne jamais se fier au front pour cette règle.
 * <p>
 * Exclus dans WebConfig : authentification, abonnement (pour pouvoir se réabonner ou changer de carte), webhooks
 * et gestion du compte utilisateur (profil, mot de passe, suppression : droit à l'effacement).
 */
@Component
@RequiredArgsConstructor
public class SubscriptionWriteGuard implements HandlerInterceptor {

	private static final Set<String> READ_METHODS = Set.of("GET", "HEAD", "OPTIONS", "TRACE");

	private final UserRepository userRepository;

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
		if (READ_METHODS.contains(request.getMethod())) {
			return true;
		}

		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication == null || !(authentication.getPrincipal() instanceof CustomUserDetails currentUser)) {
			return true; // Non authentifié : Spring Security a déjà tranché
		}

		Optional<User> user = userRepository.getUserById(currentUser.getId());
		if (user.isPresent() && !user.get().canWrite()) {
			throw new SubscriptionRequiredException("Votre abonnement n'est plus actif : le compte est en lecture seule. Abonnez-vous pour créer ou modifier vos données.");
		}
		return true;
	}
}
