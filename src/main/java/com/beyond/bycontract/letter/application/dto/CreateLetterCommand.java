package com.beyond.bycontract.letter.application.dto;

import com.beyond.bycontract.letter.domain.model.LetterKind;
import com.beyond.bycontract.letter.domain.model.SendingMethod;

import java.time.LocalDate;
import java.util.UUID;

public record CreateLetterCommand(
		LetterKind kind,
		LocalDate letterDate,
		LocalDate terminationDate,
		String senderName,
		String senderAddress,
		String recipientAddress,
		String place,
		SendingMethod sendingMethod,
		String reason,
		// Échéance à laquelle la lettre répond (facultatif)
		UUID deadlineId
) {
	public CreateLetterCommand(LetterKind kind, LocalDate letterDate, LocalDate terminationDate, String senderName, String senderAddress,
							   String recipientAddress, String place, SendingMethod sendingMethod, String reason) {
		this(kind, letterDate, terminationDate, senderName, senderAddress, recipientAddress, place, sendingMethod, reason, null);
	}
}
