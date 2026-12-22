package com.beyond.bycontract.support.domain.repository;

import com.beyond.bycontract.support.domain.model.SupportCategory;
import com.beyond.bycontract.support.domain.model.SupportMessage;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface SupportMessageRepository {

	SupportMessage save(SupportMessage message);

	/** Lecture avec verrou : l'envoi immédiat et la reprise planifiée ne peuvent pas envoyer le même message deux fois. */
	Optional<SupportMessage> findByIdForUpdate(UUID id);

	/** Message identique du même utilisateur enregistré depuis {@code since} (double clic). */
	Optional<SupportMessage> findDuplicate(UUID userId, SupportCategory category, String message, LocalDateTime since);

	/** Dates d'envoi de l'utilisateur depuis {@code since}, de la plus ancienne à la plus récente. */
	List<LocalDateTime> findCreatedAtSince(UUID userId, LocalDateTime since);

	/** Messages à envoyer ou à retenter : leur prochaine tentative est échue. */
	List<UUID> findDueIds(LocalDateTime now, int limit);

	/** Messages dont les essais sont épuisés sans avoir jamais été livrés. */
	long countExhausted();
}
