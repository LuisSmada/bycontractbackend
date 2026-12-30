package com.beyond.bycontract.shared.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

/** Construit le cookie de session « jwt » ; sa durée suit celle du jeton (JWT_EXPIRATION_MS). */
@Component
public class SessionCookieFactory {

	public static final String COOKIE_NAME = "jwt";

	private final JwtService jwtService;
	private final boolean secure;
	private final String sameSite;

	public SessionCookieFactory(
			JwtService jwtService,
			@Value("${application.cookie.secure}") boolean secure,
			@Value("${application.cookie.same-site}") String sameSite
	) {
		this.jwtService = jwtService;
		this.secure = secure;
		this.sameSite = sameSite;
	}

	public ResponseCookie create(String token) {
		return base(token).maxAge(jwtService.getExpirationSeconds()).build();
	}

	public ResponseCookie expired() {
		return base("").maxAge(0).build();
	}

	private ResponseCookie.ResponseCookieBuilder base(String value) {
		return ResponseCookie.from(COOKIE_NAME, value)
				.httpOnly(true)
				.secure(secure)
				.path("/")
				.sameSite(sameSite);
	}
}
