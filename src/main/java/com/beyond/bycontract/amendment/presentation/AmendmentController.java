package com.beyond.bycontract.amendment.presentation;

import com.beyond.bycontract.amendment.application.dto.AmendmentResponse;
import com.beyond.bycontract.amendment.application.dto.ContractVersionResponse;
import com.beyond.bycontract.amendment.application.service.AmendmentService;
import com.beyond.bycontract.amendment.presentation.dto.CreateAmendmentRequest;
import com.beyond.bycontract.amendment.presentation.dto.UpdateAmendmentRequest;
import com.beyond.bycontract.shared.utils.CustomUserDetails;
import com.beyond.bycontract.signature.application.dto.SignerCommand;
import com.beyond.bycontract.signature.presentation.dto.SendSignatureRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class AmendmentController {

	private final AmendmentService service;

	@PostMapping("/contracts/{idContract}/amendments")
	@ResponseStatus(HttpStatus.CREATED)
	public AmendmentResponse create(
			@PathVariable UUID idContract,
			@Valid @RequestBody CreateAmendmentRequest request,
			@AuthenticationPrincipal CustomUserDetails currentUser
	) {
		return service.create(idContract, currentUser.getId(), request.toInput());
	}

	// Tous statuts, du plus récent au plus ancien
	@GetMapping("/contracts/{idContract}/amendments")
	public List<AmendmentResponse> listForContract(@PathVariable UUID idContract, @AuthenticationPrincipal CustomUserDetails currentUser) {
		return service.listForContract(idContract, currentUser.getId());
	}

	// Historique : version 0 (contrat initial) puis une version par avenant appliqué, dans l'ordre chronologique
	@GetMapping("/contracts/{idContract}/versions")
	public List<ContractVersionResponse> versions(@PathVariable UUID idContract, @AuthenticationPrincipal CustomUserDetails currentUser) {
		return service.versions(idContract, currentUser.getId());
	}

	@GetMapping("/amendments/{id}")
	public AmendmentResponse get(@PathVariable UUID id, @AuthenticationPrincipal CustomUserDetails currentUser) {
		return service.get(id, currentUser.getId());
	}

	@PatchMapping("/amendments/{id}")
	public AmendmentResponse update(
			@PathVariable UUID id,
			@Valid @RequestBody UpdateAmendmentRequest request,
			@AuthenticationPrincipal CustomUserDetails currentUser
	) {
		return service.update(id, currentUser.getId(), request.toInput(), request.bodyJson(), request.bodyText());
	}

	@DeleteMapping("/amendments/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable UUID id, @AuthenticationPrincipal CustomUserDetails currentUser) {
		service.delete(id, currentUser.getId());
	}

	@GetMapping("/amendments/{id}/pdf")
	public ResponseEntity<byte[]> pdf(@PathVariable UUID id, @AuthenticationPrincipal CustomUserDetails currentUser) {
		AmendmentService.AmendmentPdf pdf = service.pdf(id, currentUser.getId());
		return ResponseEntity.ok()
				.contentType(MediaType.APPLICATION_PDF)
				.cacheControl(CacheControl.noStore())
				.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(pdf.filename()).build().toString())
				.header("X-Content-Type-Options", "nosniff")
				.body(pdf.content());
	}

	// Même corps que pour un contrat : sans signataire, le cocontractant signe ; signAsAuthor ajoute l'utilisateur en premier signataire
	@PostMapping("/amendments/{id}/signature-requests")
	@ResponseStatus(HttpStatus.CREATED)
	public AmendmentResponse sendForSignature(
			@PathVariable UUID id,
			@Valid @RequestBody(required = false) SendSignatureRequest request,
			@AuthenticationPrincipal CustomUserDetails currentUser
	) {
		List<SignerCommand> signers = request == null || request.signers() == null ? List.of() : request.signers().stream()
				.map(signer -> new SignerCommand(signer.name(), signer.email()))
				.toList();
		boolean signAsAuthor = request != null && Boolean.TRUE.equals(request.signAsAuthor());
		return service.sendForSignature(id, currentUser.getId(), signers, signAsAuthor);
	}

	@PostMapping("/amendments/{id}/signature-requests/cancel")
	public AmendmentResponse cancelSignature(@PathVariable UUID id, @AuthenticationPrincipal CustomUserDetails currentUser) {
		return service.cancelSignature(id, currentUser.getId());
	}

	// Avenant signé hors de l'application : import du PDF signé (multipart). signedAt : YYYY-MM-DD, jamais dans le futur.
	@PostMapping(value = "/amendments/{id}/signature", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
	public AmendmentResponse uploadSignature(
			@PathVariable UUID id,
			@RequestParam("file") MultipartFile file,
			@RequestParam(value = "signedAt", required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate signedAt,
			@AuthenticationPrincipal CustomUserDetails currentUser
	) {
		if (file.isEmpty()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "File is empty");
		}
		return service.uploadSigned(id, file, signedAt, currentUser.getId());
	}
}
