package com.beyond.bycontract.auth.adapter.controller;

import com.beyond.bycontract.auth.adapter.dto.*;
import com.beyond.bycontract.auth.application.dto.AuthResponseDto;
import com.beyond.bycontract.auth.application.dto.LoginRequestDto;
import com.beyond.bycontract.auth.application.dto.RegisterRequestDto;
import com.beyond.bycontract.auth.application.service.AuthService;
import com.beyond.bycontract.auth.application.service.RegistrationOtpService;
import com.beyond.bycontract.privacy.application.dto.ConsentStatusResponse;
import com.beyond.bycontract.privacy.application.service.ConsentService;
import com.beyond.bycontract.shared.security.SessionCookieFactory;
import com.beyond.bycontract.shared.utils.CustomUserDetails;
import com.beyond.bycontract.user.application.service.OnboardingTourService;
import com.beyond.bycontract.user.infrastructure.entity.UserEntity;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

	private final AuthService authService;
	private final RegistrationOtpService registrationOtpService;
	private final ConsentService consentService;
	private final OnboardingTourService onboardingTourService;
	private final SessionCookieFactory sessionCookieFactory;

	public AuthController(
			AuthService authService,
			RegistrationOtpService registrationOtpService,
			ConsentService consentService,
			OnboardingTourService onboardingTourService,
			SessionCookieFactory sessionCookieFactory
	) {
		this.authService = authService;
		this.sessionCookieFactory = sessionCookieFactory;
		this.registrationOtpService = registrationOtpService;
		this.consentService = consentService;
		this.onboardingTourService = onboardingTourService;
	}

	@PostMapping("/register")
	public ResponseEntity<?> register(@RequestBody RegisterRequestDto registerRequestDto) {
		AuthResponseDto response = authService.register(registerRequestDto);
		return buildCookieResponse(response.getToken(), "Register successfully");
	}

	@PostMapping("/login")
	public ResponseEntity<?> login(@RequestBody LoginRequestDto loginRequestDto) {
		AuthResponseDto response = authService.login(loginRequestDto);
		return buildCookieResponse(response.getToken(), "Login successfully");
	}

	private ResponseEntity<?> buildCookieResponse(String token, String message) {
		return ResponseEntity.ok()
				.header(HttpHeaders.SET_COOKIE, sessionCookieFactory.create(token).toString())
				.body(Map.of("message", message));
	}

	@GetMapping("/me")
	public ResponseEntity<GetCurrentUserResponse> getCurrentUser() {
		// Ask at the spring boot wall who is authenticated
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		CustomUserDetails currentUser = (CustomUserDetails) authentication.getPrincipal();
		ConsentStatusResponse consent = consentService.status(currentUser.getId());

		return ResponseEntity.ok(new GetCurrentUserResponse(
				currentUser.getId(),
				currentUser.getFirstName(),
				currentUser.getLastName(),
				currentUser.getUsername(),
				currentUser.getAuthorities().iterator().next().getAuthority(),
				consent.upToDate(),
				consent.currentTermsVersion(),
				onboardingTourService.get(currentUser.getId())
		));
	}


	@PostMapping("/logout")
	public ResponseEntity<?> logout() {
		return ResponseEntity.ok()
				.header(HttpHeaders.SET_COOKIE, sessionCookieFactory.expired().toString())
				.body(Map.of("message", "Logout successfully"));
	}

	@PostMapping("/forgot-password")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void forgotPassword(@Valid @RequestBody ForgotPasswordRequest request) {
		authService.processForgotPassword(request.email());
	}

	@PostMapping("/reset-password")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
		authService.processResetPassword(request.token(), request.newPassword());
	}

	@PostMapping("/register/initiate")
	public ResponseEntity<Void> initiateRegistration(@Valid @RequestBody RegisterInitiateRequest request) {
		registrationOtpService.initiateRegistration(request);
		return ResponseEntity.ok().build();
	}

	@PostMapping("/register/verify")
	public ResponseEntity<?> verifyRegistration(@Valid @RequestBody RegisterVerifyRequest request) {
		AuthResponseDto response = registrationOtpService.verifyRegistration(request);
		return buildCookieResponse(response.getToken(), "Register successfully");
	}

	@PostMapping("/register/resend")
	public ResponseEntity<Void> resendOtp(@Valid @RequestBody ResendOtpRequest request) {
		registrationOtpService.resendOtp(request);
		return ResponseEntity.ok().build();
	}
}
