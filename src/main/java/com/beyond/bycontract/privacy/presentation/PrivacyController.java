package com.beyond.bycontract.privacy.presentation;

import com.beyond.bycontract.privacy.application.dto.ConsentStatusResponse;
import com.beyond.bycontract.privacy.application.service.ConsentService;
import com.beyond.bycontract.privacy.application.service.PersonalDataExportService;
import com.beyond.bycontract.shared.utils.CustomUserDetails;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Map;

/** Droits RGPD de l'utilisateur connecté. Ces routes restent disponibles en lecture seule (abonnement expiré). */
@RestController
@RequestMapping("/api/v1/users/me")
@RequiredArgsConstructor
public class PrivacyController {

	private final PersonalDataExportService exportService;
	private final ConsentService consentService;

	@GetMapping("/export")
	public ResponseEntity<Map<String, Object>> exportMyData(@AuthenticationPrincipal CustomUserDetails currentUser) {
		Map<String, Object> data = exportService.export(currentUser.getId());

		return ResponseEntity.ok()
				.contentType(MediaType.APPLICATION_JSON)
				.cacheControl(CacheControl.noStore())
				.header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
						.filename("bycontract-export-" + LocalDate.now() + ".json").build().toString())
				.body(data);
	}

	@GetMapping("/consent")
	public ConsentStatusResponse getConsent(@AuthenticationPrincipal CustomUserDetails currentUser) {
		return consentService.status(currentUser.getId());
	}

	@PostMapping("/consent")
	public ConsentStatusResponse acceptCurrentTerms(@AuthenticationPrincipal CustomUserDetails currentUser) {
		return consentService.accept(currentUser.getId());
	}
}
