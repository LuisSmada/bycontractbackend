package com.beyond.bycontract.letter.presentation.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/**
 * L'utilisateur signe toujours la lettre en premier ; signers ajoute d'éventuels cosignataires (4 au plus).
 * Le destinataire n'a pas à signer : il reçoit la lettre signée par le moyen d'envoi choisi.
 */
public record SendLetterSignatureRequest(
		@Size(max = 4) List<@Valid SignerRequest> signers
) {
	public record SignerRequest(
			@NotBlank @Size(max = 200) String name,
			@NotBlank @Email @Size(max = 254) String email
	) {}
}
