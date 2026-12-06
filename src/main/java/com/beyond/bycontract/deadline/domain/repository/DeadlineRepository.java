package com.beyond.bycontract.deadline.domain.repository;

import com.beyond.bycontract.deadline.domain.model.Deadline;
import com.beyond.bycontract.deadline.domain.model.DeadlineStatus;
import com.beyond.bycontract.deadline.domain.model.DeadlineType;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DeadlineRepository {

	Deadline save(Deadline deadline);

	Optional<Deadline> findById(UUID id);

	// Tous statuts, triées par date d'échéance
	List<Deadline> findByContractId(UUID contractId);

	List<Deadline> findOpenSystemByContractId(UUID contractId);

	boolean existsOpenSystemByContractIdAndType(UUID contractId, DeadlineType type);

	// Archivées exclues sauf demande explicite ; mostRecentlyClosedFirst : tri par date de clôture décroissante (historique)
	List<Deadline> search(UUID ownerId, Collection<DeadlineStatus> statuses, DeadlineType type, UUID contractId, LocalDate from, LocalDate to,
						  boolean includeArchivedContracts, boolean mostRecentlyClosedFirst, int limit);

	// Échéances ouvertes des contrats non archivés d'un utilisateur (résumé)
	List<Deadline> findOpenOfActiveContractsByOwner(UUID ownerId);

	// Échéances ouvertes des contrats non archivés, tous utilisateurs (rappels)
	List<Deadline> findAllOpenOfActiveContracts();

	// Contrats signés ou actifs, non archivés, avec une date de fin mais sans aucune échéance système (reprise des données)
	List<UUID> findSignedContractIdsWithoutSystemDeadline();

	void deleteById(UUID id);

	void deleteByContractId(UUID contractId);

	// Échéances de l'utilisateur closes en DONE entre from (inclus) et to (exclu)
	List<Deadline> findDoneBetween(UUID ownerId, java.time.LocalDateTime from, java.time.LocalDateTime to);
}
