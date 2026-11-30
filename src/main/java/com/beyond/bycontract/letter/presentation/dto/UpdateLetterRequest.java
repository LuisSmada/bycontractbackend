package com.beyond.bycontract.letter.presentation.dto;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.Size;

// Corps partiel : seuls les champs présents sont modifiés
public record UpdateLetterRequest(
		@Size(max = 300) String title,
		JsonNode bodyJson,
		@Size(max = 200000) String bodyText
) {
}
