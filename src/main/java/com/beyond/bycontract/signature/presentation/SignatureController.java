package com.beyond.bycontract.signature.presentation;

import com.beyond.bycontract.shared.utils.CustomUserDetails;
import com.beyond.bycontract.signature.application.dto.SignatureRequestResponse;
import com.beyond.bycontract.signature.application.dto.SignerCommand;
import com.beyond.bycontract.signature.application.service.SignatureService;
import com.beyond.bycontract.signature.presentation.dto.SendSignatureRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/contracts/{idContract}/signature-requests")
@RequiredArgsConstructor
public class SignatureController {

	private final SignatureService service;

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public SignatureRequestResponse send(
			@PathVariable UUID idContract,
			@Valid @RequestBody(required = false) SendSignatureRequest request,
			@AuthenticationPrincipal CustomUserDetails currentUser
	) {
		List<SignerCommand> signers = request == null || request.signers() == null ? List.of() : request.signers().stream()
				.map(signer -> new SignerCommand(signer.name(), signer.email()))
				.toList();
		boolean signAsAuthor = request != null && Boolean.TRUE.equals(request.signAsAuthor());

		return service.sendForSignature(idContract, currentUser.getId(), signers, signAsAuthor);
	}

	// 204 si aucune demande n'a encore été envoyée pour ce contrat
	@GetMapping("/current")
	public ResponseEntity<SignatureRequestResponse> current(@PathVariable UUID idContract, @AuthenticationPrincipal CustomUserDetails currentUser) {
		return service.getCurrentRequest(idContract, currentUser.getId())
				.map(ResponseEntity::ok)
				.orElseGet(() -> ResponseEntity.noContent().build());
	}
}
