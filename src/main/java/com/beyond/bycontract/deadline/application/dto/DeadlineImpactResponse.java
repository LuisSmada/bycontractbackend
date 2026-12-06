package com.beyond.bycontract.deadline.application.dto;

import com.beyond.bycontract.deadline.domain.model.DeadlineOutcome;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

/**
 * Ce que le suivi des échéances a permis de traiter sur une période. Chaque contrat est compté une seule fois par résultat
 * (la reconduction et le préavis d'un même contrat ne comptent pas double). « Montant concerné » n'est pas une économie :
 * seul renegotiatedReduction est un gain mesuré.
 */
public record DeadlineImpactResponse(
		PeriodDto period,
		// Contrats dont une échéance de reconduction ou de préavis a été traitée par l'utilisateur au plus tard le jour de l'échéance
		long handledInTime,
		// Nombre de contrats par résultat (reconduction et préavis clos)
		Map<DeadlineOutcome, Long> byOutcome,
		AmountConcernedDto amountConcerned,
		// Somme des baisses de valeur réellement appliquées par avenant ; les hausses ne comptent pas
		BigDecimal renegotiatedReduction,
		EvidenceDto evidence
) {
	// from est null pour la période ALL
	public record PeriodDto(LocalDate from, LocalDate to) {}

	// Valeur des contrats : non reconduits ou résiliés, renégociés, reconduits faute de préavis envoyé
	public record AmountConcernedDto(BigDecimal notRenewed, BigDecimal renegotiated, BigDecimal missed) {}

	// Parmi les non-reconductions, résiliations et renégociations : appuyées par une lettre envoyée ou un avenant appliqué (verified), ou déclarées à la main
	public record EvidenceDto(long verified, long declared) {}
}
