package com.beyond.bycontract.auth;

import com.beyond.bycontract.shared.security.JwtService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Session glissante : le cookie « jwt » est réémis quand il reste moins de la moitié de la durée du jeton. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class SessionRenewalIntegrationTest {

	private static final String EMAIL = "ada@test.com";

	@Autowired
	private MockMvc mvc;
	@Autowired
	private ObjectMapper objectMapper;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private PasswordEncoder passwordEncoder;
	@Autowired
	private JwtService jwtService;
	@Autowired
	private UserDetailsService userDetailsService;

	private long configuredExpirationMs;

	@BeforeEach
	void seed() {
		jdbc.update("INSERT INTO users (id, email, first_name, last_name, passwd, role, stripe_subscription_status, created_at, modified_at) VALUES (?, ?, 'Ada', 'Lovelace', ?, 'USER', 'active', now(), now())",
				UUID.randomUUID(), EMAIL, passwordEncoder.encode("motdepasse1"));
		configuredExpirationMs = (long) ReflectionTestUtils.getField(jwtService, "jwtExpiration");
	}

	// Jeton valide mais avec une durée de vie restante de lifetimeMs
	private Cookie tokenWithRemainingLife(long lifetimeMs) {
		UserDetails user = userDetailsService.loadUserByUsername(EMAIL);
		ReflectionTestUtils.setField(jwtService, "jwtExpiration", lifetimeMs);
		try {
			return new Cookie("jwt", jwtService.generateToken(user));
		} finally {
			ReflectionTestUtils.setField(jwtService, "jwtExpiration", configuredExpirationMs);
		}
	}

	private List<String> setCookies(MvcResult result) {
		return result.getResponse().getHeaders(HttpHeaders.SET_COOKIE);
	}

	@Test
	void aFreshSessionIsNotRenewedOnEachRequest() throws Exception {
		MvcResult login = mvc.perform(post("/api/v1/auth/login").with(request -> {
					request.setRemoteAddr("10.7." + ThreadLocalRandom.current().nextInt(256) + "." + ThreadLocalRandom.current().nextInt(256));
					return request;
				}).contentType(MediaType.APPLICATION_JSON)
				.content(objectMapper.writeValueAsString(Map.of("email", EMAIL, "password", "motdepasse1"))))
				.andExpect(status().isOk()).andReturn();
		Cookie jwt = login.getResponse().getCookie("jwt");
		assertNotNull(jwt);
		assertEquals(configuredExpirationMs / 1000, jwt.getMaxAge(), "la durée du cookie suit JWT_EXPIRATION_MS");

		MvcResult me = mvc.perform(get("/api/v1/auth/me").cookie(jwt)).andExpect(status().isOk()).andReturn();

		assertTrue(setCookies(me).isEmpty(), "aucun nouveau cookie tant que la moitié de la durée n'est pas écoulée");
	}

	@Test
	void aSessionPastHalfItsLifeIsRenewedWithAFreshCookie() throws Exception {
		Cookie nearlyExpired = tokenWithRemainingLife(60_000);

		MvcResult me = mvc.perform(get("/api/v1/auth/me").cookie(nearlyExpired)).andExpect(status().isOk()).andReturn();

		List<String> cookies = setCookies(me);
		assertEquals(1, cookies.size(), cookies.toString());
		String renewed = cookies.get(0);
		assertTrue(renewed.startsWith("jwt="), renewed);
		assertTrue(renewed.contains("HttpOnly") && renewed.contains("Path=/"), renewed);
		assertTrue(renewed.contains("Max-Age=" + configuredExpirationMs / 1000), renewed);
		assertNotEquals(nearlyExpired.getValue(), me.getResponse().getCookie("jwt").getValue());

		// Le nouveau cookie ouvre bien la session, et n'a plus besoin d'être renouvelé
		MvcResult next = mvc.perform(get("/api/v1/auth/me").cookie(me.getResponse().getCookie("jwt"))).andExpect(status().isOk()).andReturn();
		assertTrue(setCookies(next).isEmpty());
	}

	@Test
	void anExpiredSessionIsRefusedAndNeverRenewed() throws Exception {
		Cookie expired = tokenWithRemainingLife(-1_000);

		MvcResult me = mvc.perform(get("/api/v1/auth/me").cookie(expired)).andReturn();

		assertEquals(403, me.getResponse().getStatus());
		assertTrue(setCookies(me).isEmpty());
	}

	@Test
	void logoutOnANearlyExpiredSessionOnlyDeletesTheCookie() throws Exception {
		Cookie nearlyExpired = tokenWithRemainingLife(60_000);

		MvcResult logout = mvc.perform(post("/api/v1/auth/logout").cookie(nearlyExpired)).andExpect(status().isOk()).andReturn();

		List<String> cookies = setCookies(logout);
		assertEquals(1, cookies.size(), cookies.toString());
		assertTrue(cookies.get(0).contains("Max-Age=0"), cookies.get(0));
	}
}
