package com.beyond.bycontract.signature.presentation.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * Corps facultatif : sans signataire, le cocontractant du contrat signe.
 */
public record SendSignatureRequest(
		@Size(max = 5) List<@Valid SignerRequest> signers,
		// Ajoute l'utilisateur lui-même comme premier signataire
		Boolean signAsAuthor
) {
	public record SignerRequest(
			@NotBlank @Size(max = 200) String name,
			@NotBlank @Email @Size(max = 254) String email
	) {}
}
