package com.beyond.bycontract.email.domain.model;

import com.beyond.bycontract.contract.domain.model.ContractCurrency;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Contenu d'un e-mail de rappel d'une échéance. */
public record DeadlineReminder(
		String subject,
		String title,
		String contractName,
		// Cocontractant, null si inconnu
		String partyName,
		LocalDate dueDate,
		// Date de reconduction ou de fin du contrat quand elle diffère de l'échéance (cas du préavis), sinon null
		LocalDate contractEndDate,
		// Jours restants ; négatif si l'échéance est dépassée
		long daysLeft,
		// Argent qui se reconduit si rien n'est fait, null s'il n'y en a pas ; exprimé dans currency
		BigDecimal amountAtStake,
		ContractCurrency currency,
		// Le préavis est une échéance dont le dépassement entraîne une reconduction
		boolean noticeDeadline,
		String deadlineUrl,
		String letterUrl,
		String doneUrl
) {
}
