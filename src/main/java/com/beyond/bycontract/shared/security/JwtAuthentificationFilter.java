package com.beyond.bycontract.shared.security;

import com.beyond.bycontract.shared.utils.CustomUserDetails;
import com.beyond.bycontract.shared.utils.CustomUserDetailsService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jspecify.annotations.NonNull;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

@Component
public class JwtAuthentificationFilter extends OncePerRequestFilter {
	private final JwtService jwtService;
	private final UserDetailsService userDetailsService;
	private final SessionCookieFactory sessionCookieFactory;

	public JwtAuthentificationFilter(JwtService jwtService, UserDetailsService userDetailsService, SessionCookieFactory sessionCookieFactory) {
		this.jwtService = jwtService;
		this.userDetailsService = userDetailsService;
		this.sessionCookieFactory = sessionCookieFactory;
	}

	@Override
	protected boolean shouldNotFilter(
			@NonNull HttpServletRequest request
	) {
		String path = request.getServletPath();
		return HttpMethod.OPTIONS.matches(request.getMethod()) ||
				"/api/v1/auth/login".equals(path) ||
				"/api/v1/auth/register".equals(path) ||
				path.equals("/api/v1/webhooks/stripe") ||
				path.equals("/api/v1/webhooks/docuseal") ||
				path.startsWith("/api/v1/calendar/") ||
				path.startsWith("/swagger-ui/") ||
				path.startsWith("/v3/api-docs/");
	}

	protected void doFilterInternal(
			@NonNull HttpServletRequest request,
			@NonNull HttpServletResponse response,
			@NonNull FilterChain filterChain
	) throws ServletException, IOException {

		String jwt = null;

		if (request.getCookies() != null) {
			for (jakarta.servlet.http.Cookie cookie : request.getCookies()) {
				if ("jwt".equals(cookie.getName())) {
					jwt = cookie.getValue();
					break;
				}
			}
		}

		// Si aucun cookie n'a été trouvé, on laisse passer (sera bloqué plus tard si route protégée)
		if (jwt == null) {
			filterChain.doFilter(request, response);
			return;
		}

		//If the email exists and the users is not already connected in this context
		try {
			//Extract the email from the token
			String userEmail = jwtService.extractUsername(jwt);

			if (userEmail != null && SecurityContextHolder.getContext().getAuthentication() == null) {
				//Find the user in the database by his email

				UserDetails userDetails = this.userDetailsService.loadUserByUsername(userEmail);

				//if is token is valid, say to spring that the user is authenticated
				if (jwtService.isTokenValid(jwt, userDetails)) {
					UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
					authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
					SecurityContextHolder.getContext().setAuthentication(authToken);
					renewSessionIfNeeded(request, response, jwt, userDetails);
				}
			}
		} catch (Exception ignored) {
		}


		//Give the next to the controller or the next filter (like a middleware)
		filterChain.doFilter(request, response);

	}

	// Session glissante : un utilisateur actif n'est pas déconnecté au bout de la durée du jeton
	private void renewSessionIfNeeded(HttpServletRequest request, HttpServletResponse response, String jwt, UserDetails userDetails) {
		if (request.getRequestURI().endsWith("/auth/logout") || !jwtService.shouldRenew(jwt)) {
			return;
		}
		response.addHeader(HttpHeaders.SET_COOKIE, sessionCookieFactory.create(jwtService.generateToken(userDetails)).toString());
	}
}
