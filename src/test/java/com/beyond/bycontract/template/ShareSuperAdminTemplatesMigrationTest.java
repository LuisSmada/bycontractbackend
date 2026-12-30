package com.beyond.bycontract.template;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Migration V12 : les modèles d'un SUPER_ADMIN deviennent partagés, ceux des autres utilisateurs ne bougent pas. */
@SpringBootTest
@Transactional
class ShareSuperAdminTemplatesMigrationTest {

	@Autowired
	private JdbcTemplate jdbc;

	private UUID insertUser(String email, String role) {
		UUID id = UUID.randomUUID();
		jdbc.update("INSERT INTO users (id, email, first_name, last_name, passwd, role, created_at, modified_at) VALUES (?, ?, 'A', 'B', 'x', ?, now(), now())", id, email, role);
		return id;
	}

	private UUID insertTemplate(UUID author, Boolean shared) {
		UUID id = UUID.randomUUID();
		jdbc.update("INSERT INTO templates (id, name, body, template_status, id_author, shared, created_at, modified_at) VALUES (?, 'tpl', '{}'::jsonb, 'ACTIVE', ?, ?, now(), now())", id, author, shared);
		return id;
	}

	private Boolean shared(UUID template) {
		return jdbc.queryForObject("SELECT shared FROM templates WHERE id = ?", Boolean.class, template);
	}

	private void runMigration() throws Exception {
		String sql = new ClassPathResource("db/migration/V12__share_super_admin_templates.sql").getContentAsString(StandardCharsets.UTF_8);
		jdbc.execute(sql);
	}

	@Test
	void superAdminTemplatesBecomeSharedWhateverTheirPreviousValueAndOthersAreUntouched() throws Exception {
		UUID admin = insertUser("admin@test.com", "SUPER_ADMIN");
		UUID user = insertUser("user@test.com", "USER");
		UUID adminNotShared = insertTemplate(admin, false);
		UUID adminNull = insertTemplate(admin, null);
		UUID adminAlreadyShared = insertTemplate(admin, true);
		UUID userTemplate = insertTemplate(user, false);
		UUID userNull = insertTemplate(user, null);

		runMigration();

		assertEquals(true, shared(adminNotShared));
		assertEquals(true, shared(adminNull));
		assertEquals(true, shared(adminAlreadyShared));
		assertEquals(false, shared(userTemplate));
		assertNull(shared(userNull));
	}

	@Test
	void runningTheMigrationTwiceChangesNothingMore() throws Exception {
		UUID admin = insertUser("admin2@test.com", "SUPER_ADMIN");
		UUID template = insertTemplate(admin, false);

		runMigration();
		runMigration();

		assertEquals(true, shared(template));
	}
}
