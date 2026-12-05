package com.beyond.bycontract.deadline.application.service;

import com.beyond.bycontract.deadline.domain.model.Deadline;
import com.beyond.bycontract.deadline.domain.repository.DeadlineRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.UUID;

/** Vérifie qu'une lettre ou un avenant peut être rattaché à une échéance. */
@Service
@RequiredArgsConstructor
public class DeadlineLinkService {

	private final DeadlineRepository deadlineRepository;

	/**
	 * @return l'identifiant à enregistrer (null si aucune échéance n'est demandée)
	 * @throws IllegalArgumentException si l'échéance n'existe pas, n'appartient pas à l'utilisateur ou au contrat, ou n'est plus ouverte
	 */
	public UUID validate(UUID deadlineId, UUID contractId, UUID idRequester) {
		if (deadlineId == null) {
			return null;
		}
		// Même message pour une échéance inconnue ou étrangère : ne pas révéler l'existence de celles des autres
		Deadline deadline = deadlineRepository.findById(deadlineId)
				.filter(found -> found.getOwnerId().equals(idRequester) && found.getContractId().equals(contractId))
				.orElseThrow(() -> new IllegalArgumentException("L'échéance indiquée n'existe pas ou n'appartient pas à ce contrat."));
		if (!deadline.isOpen()) {
			throw new IllegalArgumentException("L'échéance indiquée est déjà clôturée.");
		}
		return deadlineId;
	}
}
