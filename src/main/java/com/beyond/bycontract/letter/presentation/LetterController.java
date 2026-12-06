package com.beyond.bycontract.letter.presentation;

import com.beyond.bycontract.letter.application.dto.LetterResponse;
import com.beyond.bycontract.letter.application.service.LetterService;
import com.beyond.bycontract.letter.presentation.dto.CreateLetterRequest;
import com.beyond.bycontract.letter.presentation.dto.MarkLetterSentRequest;
import com.beyond.bycontract.letter.presentation.dto.SendLetterSignatureRequest;
import com.beyond.bycontract.letter.presentation.dto.UpdateLetterRequest;
import com.beyond.bycontract.shared.utils.CustomUserDetails;
import com.beyond.bycontract.signature.application.dto.SignerCommand;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class LetterController {

	private final LetterService service;

	@PostMapping("/contracts/{idContract}/letters")
	@ResponseStatus(HttpStatus.CREATED)
	public LetterResponse create(
			@PathVariable UUID idContract,
			@Valid @RequestBody CreateLetterRequest request,
			@AuthenticationPrincipal CustomUserDetails currentUser
	) {
		return service.create(idContract, currentUser.getId(), request.toCommand());
	}

	@GetMapping("/contracts/{idContract}/letters")
	public List<LetterResponse> listForContract(@PathVariable UUID idContract, @AuthenticationPrincipal CustomUserDetails currentUser) {
		return service.listForContract(idContract, currentUser.getId());
	}

	@GetMapping("/letters/{id}")
	public LetterResponse get(@PathVariable UUID id, @AuthenticationPrincipal CustomUserDetails currentUser) {
		return service.get(id, currentUser.getId());
	}

	@PatchMapping("/letters/{id}")
	public LetterResponse update(
			@PathVariable UUID id,
			@Valid @RequestBody UpdateLetterRequest request,
			@AuthenticationPrincipal CustomUserDetails currentUser
	) {
		return service.update(id, currentUser.getId(), request.title(), request.bodyJson(), request.bodyText());
	}

	@DeleteMapping("/letters/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable UUID id, @AuthenticationPrincipal CustomUserDetails currentUser) {
		service.delete(id, currentUser.getId());
	}

	@GetMapping("/letters/{id}/pdf")
	public ResponseEntity<byte[]> pdf(@PathVariable UUID id, @AuthenticationPrincipal CustomUserDetails currentUser) {
		LetterService.LetterPdf pdf = service.pdf(id, currentUser.getId());
		return ResponseEntity.ok()
				.contentType(MediaType.APPLICATION_PDF)
				.cacheControl(CacheControl.noStore())
				.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(pdf.filename()).build().toString())
				.header("X-Content-Type-Options", "nosniff")
				.body(pdf.content());
	}

	// Corps facultatif : l'utilisateur signe toujours ; signers ajoute des cosignataires
	@PostMapping("/letters/{id}/signature-requests")
	@ResponseStatus(HttpStatus.CREATED)
	public LetterResponse sendForSignature(
			@PathVariable UUID id,
			@Valid @RequestBody(required = false) SendLetterSignatureRequest request,
			@AuthenticationPrincipal CustomUserDetails currentUser
	) {
		List<SignerCommand> signers = request == null || request.signers() == null ? List.of() : request.signers().stream()
				.map(signer -> new SignerCommand(signer.name(), signer.email()))
				.toList();
		return service.sendForSignature(id, currentUser.getId(), signers);
	}

	@PostMapping("/letters/{id}/signature-requests/cancel")
	public LetterResponse cancelSignature(@PathVariable UUID id, @AuthenticationPrincipal CustomUserDetails currentUser) {
		return service.cancelSignature(id, currentUser.getId());
	}

	// L'utilisateur confirme l'envoi de la lettre : envoyée dans les délais, elle clôt les échéances de reconduction et de préavis
	@PostMapping("/letters/{id}/sent")
	public LetterResponse markSent(
			@PathVariable UUID id,
			@Valid @RequestBody(required = false) MarkLetterSentRequest request,
			@AuthenticationPrincipal CustomUserDetails currentUser
	) {
		return service.markSent(id, currentUser.getId(), request == null ? null : request.sentAt(), request == null ? null : request.sendingMethod());
	}
}
