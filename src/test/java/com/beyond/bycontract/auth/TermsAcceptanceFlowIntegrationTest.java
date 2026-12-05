package com.beyond.bycontract.auth;

import com.beyond.bycontract.auth.adapter.dto.OtpRequestedEvent;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Parcours HTTP complet du consentement aux CGU : inscription, déconnexion, reconnexion, puis /auth/me. */
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
@Import(TermsAcceptanceFlowIntegrationTest.OtpCaptureConfig.class)
class TermsAcceptanceFlowIntegrationTest {

	static final List<OtpRequestedEvent> SENT_OTPS = new ArrayList<>();

	@TestConfiguration
	static class OtpCaptureConfig {
		@Bean
		OtpCapture otpCapture() {
			return new OtpCapture();
		}
	}

	static class OtpCapture {
		@EventListener
		void on(OtpRequestedEvent event) {
			SENT_OTPS.add(event);
		}
	}

	@Autowired
	private MockMvc mvc;
	@Autowired
	private ObjectMapper objectMapper;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private PasswordEncoder passwordEncoder;

	@BeforeEach
	void clear() {
		SENT_OTPS.clear();
	}

	private String json(Object body) throws Exception {
		return objectMapper.writeValueAsString(body);
	}

	private Cookie loginCookie(String email, String password) throws Exception {
		MvcResult login = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
				.content(json(Map.of("email", email, "password", password))))
				.andExpect(status().isOk())
				.andReturn();
		Cookie cookie = login.getResponse().getCookie("jwt");
		assertNotNull(cookie);
		return cookie;
	}

	private void expectTermsUpToDate(Cookie cookie, boolean expected) throws Exception {
		mvc.perform(get("/api/v1/auth/me").cookie(cookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.termsUpToDate").value(expected))
				.andExpect(jsonPath("$.currentTermsVersion").isNotEmpty());
	}

	@Test
	void directRegistrationThenLogoutThenLoginIsUpToDate() throws Exception {
		mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
				.content(json(Map.of("firstName", "Ada", "lastName", "Lovelace", "email", "ada@test.com", "password", "motdepasse1", "acceptTerms", true))))
				.andExpect(status().isOk());
		mvc.perform(post("/api/v1/auth/logout")).andExpect(status().isOk());

		expectTermsUpToDate(loginCookie("ada@test.com", "motdepasse1"), true);
	}

	@Test
	void otpRegistrationThenLogoutThenLoginIsUpToDate() throws Exception {
		mvc.perform(post("/api/v1/auth/register/initiate").contentType(MediaType.APPLICATION_JSON)
				.content(json(Map.of("firstName", "Grace", "lastName", "Hopper", "email", "grace@test.com", "password", "motdepasse1", "acceptTerms", true))))
				.andExpect(status().isOk());
		String otp = SENT_OTPS.get(0).otpCode();

		MvcResult verify = mvc.perform(post("/api/v1/auth/register/verify").contentType(MediaType.APPLICATION_JSON)
				.content(json(Map.of("email", "grace@test.com", "otp", otp))))
				.andExpect(status().isOk())
				.andReturn();
		// Juste après l'inscription, avec le cookie reçu
		expectTermsUpToDate(verify.getResponse().getCookie("jwt"), true);

		mvc.perform(post("/api/v1/auth/logout")).andExpect(status().isOk());
		expectTermsUpToDate(loginCookie("grace@test.com", "motdepasse1"), true);
	}

	@Test
	void legacyAccountMustAcceptOnceThenStaysUpToDate() throws Exception {
		jdbc.update("INSERT INTO users (id, email, first_name, last_name, passwd, role, created_at, modified_at) VALUES (?, 'legacy@test.com', 'Old', 'User', ?, 'USER', now(), now())",
				UUID.randomUUID(), passwordEncoder.encode("motdepasse1"));

		Cookie cookie = loginCookie("legacy@test.com", "motdepasse1");
		expectTermsUpToDate(cookie, false);

		mvc.perform(post("/api/v1/users/me/consent").cookie(cookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.upToDate").value(true));

		expectTermsUpToDate(cookie, true);
		mvc.perform(post("/api/v1/auth/logout")).andExpect(status().isOk());
		expectTermsUpToDate(loginCookie("legacy@test.com", "motdepasse1"), true);
		assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM users WHERE email = 'legacy@test.com' AND terms_accepted_at IS NOT NULL", Integer.class));
	}
}
