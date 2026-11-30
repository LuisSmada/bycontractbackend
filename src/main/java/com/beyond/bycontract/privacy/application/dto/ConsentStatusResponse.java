package com.beyond.bycontract.privacy.application.dto;

import java.time.LocalDateTime;

public record ConsentStatusResponse(
		String termsVersion,
		LocalDateTime termsAcceptedAt,
		String currentTermsVersion,
		boolean upToDate
) {
}
