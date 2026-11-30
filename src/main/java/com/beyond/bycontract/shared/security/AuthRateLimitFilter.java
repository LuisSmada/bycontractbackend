package com.beyond.bycontract.shared.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Limite le nombre de requêtes par minute, par adresse IP et par route, sur les routes d'authentification
 * (protection contre la force brute et l'énumération de comptes, art. 32 RGPD).
 * Le compteur est en mémoire : avec plusieurs instances, la limite s'applique par instance.
 */
@Component
public class AuthRateLimitFilter extends OncePerRequestFilter {

	private static final long WINDOW_MILLIS = 60_000;
	private static final int CLEANUP_THRESHOLD = 10_000;

	private static final Set<String> LIMITED_PATHS = Set.of(
			"/api/v1/auth/login",
			"/api/v1/auth/register",
			"/api/v1/auth/register/initiate",
			"/api/v1/auth/register/verify",
			"/api/v1/auth/register/resend",
			"/api/v1/auth/forgot-password",
			"/api/v1/auth/reset-password"
	);

	private final int maxPerMinute;
	private final LongSupplier clock;
	private final Map<String, Deque<Long>> hits = new ConcurrentHashMap<>();

	@Autowired
	public AuthRateLimitFilter(@Value("${app.security.rate-limit.auth-per-minute:10}") int maxPerMinute) {
		this(maxPerMinute, System::currentTimeMillis);
	}

	AuthRateLimitFilter(int maxPerMinute, LongSupplier clock) {
		this.maxPerMinute = maxPerMinute;
		this.clock = clock;
	}

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return maxPerMinute <= 0
				|| !HttpMethod.POST.matches(request.getMethod())
				|| !LIMITED_PATHS.contains(request.getRequestURI());
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
		long now = clock.getAsLong();
		String key = request.getRemoteAddr() + "|" + request.getRequestURI();

		long retryAfterSeconds = registerHit(key, now);
		if (retryAfterSeconds > 0) {
			response.setStatus(429);
			response.setHeader("Retry-After", String.valueOf(retryAfterSeconds));
			response.setContentType(MediaType.APPLICATION_JSON_VALUE);
			response.setCharacterEncoding(StandardCharsets.UTF_8.name());
			response.getWriter().write("{\"status\":429,\"error\":\"Trop de requêtes\",\"message\":\"Trop de tentatives. Réessayez dans quelques instants.\",\"timestamp\":\""
					+ LocalDateTime.now() + "\"}");
			return;
		}
		chain.doFilter(request, response);
	}

	/** Enregistre la requête ; retourne 0 si elle est autorisée, sinon le nombre de secondes avant de pouvoir réessayer. */
	private long registerHit(String key, long now) {
		if (hits.size() > CLEANUP_THRESHOLD) {
			hits.values().removeIf(window -> isIdle(window, now));
		}

		Deque<Long> window = hits.computeIfAbsent(key, k -> new ArrayDeque<>());
		synchronized (window) {
			while (!window.isEmpty() && now - window.peekFirst() >= WINDOW_MILLIS) {
				window.pollFirst();
			}
			if (window.size() >= maxPerMinute) {
				return Math.max(1, (WINDOW_MILLIS - (now - window.peekFirst()) + 999) / 1000);
			}
			window.addLast(now);
			return 0;
		}
	}

	private boolean isIdle(Deque<Long> window, long now) {
		synchronized (window) {
			return window.isEmpty() || now - window.peekLast() >= WINDOW_MILLIS;
		}
	}
}
