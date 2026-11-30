package com.beyond.bycontract.letter.application.dto;

import com.beyond.bycontract.letter.domain.model.LetterKind;
import com.beyond.bycontract.letter.domain.model.SendingMethod;

import java.time.LocalDate;

public record CreateLetterCommand(
		LetterKind kind,
		LocalDate letterDate,
		LocalDate terminationDate,
		String senderName,
		String senderAddress,
		String recipientAddress,
		String place,
		SendingMethod sendingMethod,
		String reason
) {
}
