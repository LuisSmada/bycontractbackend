package com.beyond.bycontract.auth;

import com.beyond.bycontract.auth.application.service.AuthService;
import com.beyond.bycontract.email.domain.repository.EmailRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

@SpringBootTest
@Transactional
class PasswordResetTokenIntegrationTest {

	@Autowired
	private AuthService authService;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private EntityManager entityManager;
	@MockitoBean
	private EmailRepository emailRepository;

	@Test
	void theResetTokenIsStoredHashedAndWorksOnlyOnce() {
		UUID id = UUID.randomUUID();
		jdbc.update("INSERT INTO users (id, email, first_name, last_name, passwd, role, created_at, modified_at) VALUES (?, 'reset@test.com', 'R', 'S', 'old-hash', 'USER', now(), now())", id);

		authService.processForgotPassword("reset@test.com");
		entityManager.flush();

		ArgumentCaptor<String> url = ArgumentCaptor.forClass(String.class);
		verify(emailRepository).sendPasswordResetEmail(eq("reset@test.com"), url.capture());
		String rawToken = url.getValue().substring(url.getValue().indexOf("token=") + "token=".length());

		String stored = jdbc.queryForObject("SELECT token FROM password_reset_tokens WHERE id_user = ?", String.class, id);
		assertNotEquals(rawToken, stored);
		assertEquals(64, stored.length());

		authService.processResetPassword(rawToken, "nouveau-mot-de-passe");
		entityManager.flush();

		assertNotEquals("old-hash", jdbc.queryForObject("SELECT passwd FROM users WHERE id = ?", String.class, id));
		assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM password_reset_tokens WHERE id_user = ?", Integer.class, id));
		assertThrows(IllegalArgumentException.class, () -> authService.processResetPassword(rawToken, "autre-mot-de-passe"));
		assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM privacy_audit_log WHERE user_ref = ? AND action = 'PASSWORD_RESET'", Integer.class, id));
	}

	@Test
	void theHashStoredInTheDatabaseCannotBeUsedAsAToken() {
		UUID id = UUID.randomUUID();
		jdbc.update("INSERT INTO users (id, email, first_name, last_name, passwd, role, created_at, modified_at) VALUES (?, 'reset2@test.com', 'R', 'S', 'old-hash', 'USER', now(), now())", id);
		authService.processForgotPassword("reset2@test.com");
		entityManager.flush();
		String stored = jdbc.queryForObject("SELECT token FROM password_reset_tokens WHERE id_user = ?", String.class, id);

		assertThrows(IllegalArgumentException.class, () -> authService.processResetPassword(stored, "nouveau-mot-de-passe"));
	}
}
