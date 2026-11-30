package com.beyond.bycontract.privacy.application.service;

import com.beyond.bycontract.privacy.application.dto.ConsentStatusResponse;
import com.beyond.bycontract.privacy.domain.model.PrivacyAuditAction;
import com.beyond.bycontract.privacy.domain.repository.PrivacyAuditLogRepository;
import com.beyond.bycontract.user.domain.exception.UserNotFoundException;
import com.beyond.bycontract.user.domain.model.User;
import com.beyond.bycontract.user.domain.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.UUID;

/** Preuve du consentement aux CGU et à la politique de confidentialité (art. 7 RGPD). */
@Service
public class ConsentService {

	private final UserRepository userRepository;
	private final PrivacyAuditLogRepository auditLog;
	private final Clock clock;
	private final String currentTermsVersion;

	public ConsentService(
			UserRepository userRepository,
			PrivacyAuditLogRepository auditLog,
			Clock clock,
			@Value("${app.legal.terms-version}") String currentTermsVersion
	) {
		this.userRepository = userRepository;
		this.auditLog = auditLog;
		this.clock = clock;
		this.currentTermsVersion = currentTermsVersion;
	}

	public String currentTermsVersion() {
		return currentTermsVersion;
	}

	/** À appeler à l'inscription : le consentement doit être explicite. */
	public void requireAcceptance(Boolean accepted) {
		if (!Boolean.TRUE.equals(accepted)) {
			throw new IllegalArgumentException("L'acceptation des CGU et de la politique de confidentialité est obligatoire.");
		}
	}

	/** Horodate l'acceptation sur l'utilisateur qui va être créé. */
	public void stampAcceptance(User user) {
		user.acceptTerms(currentTermsVersion, LocalDateTime.now(clock));
	}

	/** Trace l'acceptation d'un utilisateur déjà créé. */
	public void recordAcceptance(UUID idUser) {
		auditLog.record(idUser, PrivacyAuditAction.TERMS_ACCEPTED);
	}

	@Transactional(readOnly = true)
	public ConsentStatusResponse status(UUID idUser) {
		return toResponse(findUser(idUser));
	}

	/** Un utilisateur existant accepte la version en vigueur. */
	@Transactional
	public ConsentStatusResponse accept(UUID idUser) {
		User user = findUser(idUser);
		stampAcceptance(user);
		User saved = userRepository.updateUser(user);
		recordAcceptance(idUser);
		return toResponse(saved);
	}

	private User findUser(UUID idUser) {
		return userRepository.getUserById(idUser).orElseThrow(() -> new UserNotFoundException(idUser));
	}

	private ConsentStatusResponse toResponse(User user) {
		return new ConsentStatusResponse(user.getTermsVersion(), user.getTermsAcceptedAt(), currentTermsVersion, user.hasAcceptedTerms(currentTermsVersion));
	}
}
