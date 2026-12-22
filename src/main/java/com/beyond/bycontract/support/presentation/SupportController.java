package com.beyond.bycontract.support.presentation;

import com.beyond.bycontract.shared.utils.CustomUserDetails;
import com.beyond.bycontract.support.application.dto.SupportMessageResponse;
import com.beyond.bycontract.support.application.service.SupportService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/support")
@RequiredArgsConstructor
public class SupportController {

	private final SupportService service;

	// 202 : le message est enregistré, l'e-mail part ensuite (et est retenté en cas de panne)
	@PostMapping("/messages")
	@ResponseStatus(HttpStatus.ACCEPTED)
	public SupportMessageResponse send(@RequestBody SupportMessageRequest request, @AuthenticationPrincipal CustomUserDetails currentUser) {
		return service.submit(currentUser.getId(), request.category(), request.message(), request.pagePath());
	}
}
