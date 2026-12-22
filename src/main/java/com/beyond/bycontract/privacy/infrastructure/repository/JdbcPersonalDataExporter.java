package com.beyond.bycontract.privacy.infrastructure.repository;

import com.beyond.bycontract.privacy.domain.repository.PersonalDataExporter;
import com.beyond.bycontract.user.domain.exception.UserNotFoundException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Export complet et lisible par machine (JSON). Toutes les lignes sont lues avec « SELECT * » pour qu'aucune
 * donnée ajoutée plus tard ne soit oubliée ; seuls les champs purement techniques (clés S3, identifiant DocuSeal,
 * numéro de version) sont masqués. Le compte, lui, est lu avec une liste blanche pour ne jamais exposer le hash du mot de passe
 * ni les identifiants Stripe.
 */
@Repository
@RequiredArgsConstructor
public class JdbcPersonalDataExporter implements PersonalDataExporter {

	private static final Set<String> HIDDEN_COLUMNS = Set.of(
			"version", "external_id", "signed_document_key", "audit_log_key", "signed_pdf_key"
	);

	private final JdbcTemplate jdbc;
	private final ObjectMapper objectMapper;

	@Override
	public Map<String, Object> export(UUID idUser) {
		List<Map<String, Object>> accounts = rows("""
				SELECT id, first_name, last_name, email, role, created_at, modified_at, terms_accepted_at, terms_version,
				       stripe_subscription_status, trial_end_date, plan_name, plan_price, current_period_end, card_brand, card_last_4
				FROM users WHERE id = ?
				""", idUser);
		if (accounts.isEmpty()) {
			throw new UserNotFoundException(idUser);
		}

		List<Map<String, Object>> companies = rows("SELECT * FROM companies WHERE id_creator = ? ORDER BY created_at", idUser);
		attachOne(companies, "mainContact", rows(
				"SELECT * FROM main_contact_companies WHERE id_company IN (SELECT id FROM companies WHERE id_creator = ?)", idUser), "idCompany");

		List<Map<String, Object>> contracts = rows("SELECT * FROM contracts WHERE id_author = ? ORDER BY created_at", idUser);
		attachOne(contracts, "content", rows("""
				SELECT cc.*, (cc.signed_pdf_key IS NOT NULL) AS has_signed_pdf FROM contract_contents cc
				WHERE cc.id_contract IN (SELECT id FROM contracts WHERE id_author = ?)
				""", idUser), "idContract");
		attachMany(contracts, "signatureRequests", rows("""
				SELECT sr.*, (sr.signed_document_key IS NOT NULL) AS has_signed_document FROM signature_requests sr
				WHERE sr.id_contract IN (SELECT id FROM contracts WHERE id_author = ?) ORDER BY sr.created_at
				""", idUser), "idContract");

		Map<String, Object> result = new LinkedHashMap<>();
		result.put("account", accounts.get(0));
		result.put("companies", companies);
		result.put("particularStakeholders", rows("SELECT * FROM particular_stakeholders WHERE id_creator = ? ORDER BY created_at", idUser));
		result.put("templates", rows("SELECT * FROM templates WHERE id_author = ? ORDER BY created_at", idUser));
		result.put("contracts", contracts);
		result.put("amendments", rows("SELECT * FROM amendments WHERE owner_id = ? ORDER BY contract_id, number", idUser));
		result.put("letters", rows("SELECT * FROM letters WHERE owner_id = ? ORDER BY created_at", idUser));
		result.put("deadlines", rows("SELECT * FROM deadlines WHERE owner_id = ? ORDER BY due_date", idUser));
		result.put("deadlineEvents", rows("SELECT e.* FROM deadline_events e WHERE e.deadline_id IN (SELECT id FROM deadlines WHERE owner_id = ?) ORDER BY e.occurred_at", idUser));
		result.put("notifications", rows("SELECT * FROM notifications WHERE user_id = ? ORDER BY created_at", idUser));
		result.put("supportMessages", rows("SELECT * FROM support_messages WHERE user_id = ? ORDER BY created_at", idUser));
		result.put("privacyAuditLog", rows("SELECT action, created_at FROM privacy_audit_log WHERE user_ref = ? ORDER BY created_at", idUser));
		return result;
	}

	private List<Map<String, Object>> rows(String sql, UUID idUser) {
		List<Map<String, Object>> rows = new ArrayList<>();
		for (Map<String, Object> raw : jdbc.queryForList(sql, idUser)) {
			Map<String, Object> row = new LinkedHashMap<>();
			raw.forEach((column, value) -> {
				if (!HIDDEN_COLUMNS.contains(column)) {
					row.put(toCamelCase(column), normalize(value));
				}
			});
			rows.add(row);
		}
		return rows;
	}

	// Rattache à chaque parent (par id) l'unique ligne enfant qui le référence, en retirant la clé étrangère
	private void attachOne(List<Map<String, Object>> parents, String name, List<Map<String, Object>> children, String foreignKey) {
		Map<Object, Map<String, Object>> byParent = new LinkedHashMap<>();
		for (Map<String, Object> child : children) {
			byParent.put(child.remove(foreignKey), child);
		}
		parents.forEach(parent -> parent.put(name, byParent.get(parent.get("id"))));
	}

	private void attachMany(List<Map<String, Object>> parents, String name, List<Map<String, Object>> children, String foreignKey) {
		Map<Object, List<Map<String, Object>>> byParent = new LinkedHashMap<>();
		for (Map<String, Object> child : children) {
			byParent.computeIfAbsent(child.remove(foreignKey), key -> new ArrayList<>()).add(child);
		}
		parents.forEach(parent -> parent.put(name, byParent.getOrDefault(parent.get("id"), List.of())));
	}

	private Object normalize(Object value) {
		if (value == null) {
			return null;
		}
		if (value instanceof Timestamp timestamp) {
			return timestamp.toLocalDateTime().toString();
		}
		if (value instanceof java.sql.Date date) {
			return date.toLocalDate().toString();
		}
		if (value instanceof UUID) {
			return value.toString();
		}
		// Colonnes jsonb (corps du contrat, signataires...) : renvoyées comme du vrai JSON, pas comme une chaîne
		if ("org.postgresql.util.PGobject".equals(value.getClass().getName())) {
			try {
				return objectMapper.readTree(value.toString());
			} catch (Exception e) {
				return value.toString();
			}
		}
		return value;
	}

	private static String toCamelCase(String column) {
		StringBuilder builder = new StringBuilder();
		boolean upper = false;
		for (char c : column.toCharArray()) {
			if (c == '_') {
				upper = true;
			} else {
				builder.append(upper ? Character.toUpperCase(c) : c);
				upper = false;
			}
		}
		return builder.toString();
	}
}
