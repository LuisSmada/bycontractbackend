package com.beyond.bycontract.template;

import com.beyond.bycontract.contract.application.dto.CreateContractCommand;
import com.beyond.bycontract.contract.application.service.ContractService;
import com.beyond.bycontract.contract.domain.model.ContractStatus;
import com.beyond.bycontract.contract.domain.model.ContractType;
import com.beyond.bycontract.shared.exception.ConflictException;
import com.beyond.bycontract.shared.exception.ResourceNotFoundException;
import com.beyond.bycontract.template.application.dto.CreateTemplateCommand;
import com.beyond.bycontract.template.application.dto.FindTemplateResponse;
import com.beyond.bycontract.template.application.dto.TemplateResponse;
import com.beyond.bycontract.template.application.dto.TemplateVariablesResponse;
import com.beyond.bycontract.template.application.dto.UpdateTemplateCommand;
import com.beyond.bycontract.template.application.service.TemplateService;
import com.beyond.bycontract.template.application.service.TemplateService.VariablePatch;
import com.beyond.bycontract.template.domain.model.TemplateScope;
import com.beyond.bycontract.template.domain.model.TemplateStatus;
import com.beyond.bycontract.template.domain.model.TemplateVariable;
import com.beyond.bycontract.template.domain.model.VariableType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Modèles partagés par les SUPER_ADMIN, type de contrat et variables. */
@SpringBootTest
@Transactional
class TemplateIntegrationTest {

	@Autowired
	private TemplateService templateService;
	@Autowired
	private ContractService contractService;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private EntityManager entityManager;
	@Autowired
	private ObjectMapper objectMapper;

	private UUID user;
	private UUID admin;
	private UUID superAdmin;
	private UUID otherSuperAdmin;

	@BeforeEach
	void seed() {
		user = insertUser("user@test.com", "USER");
		admin = insertUser("admin@test.com", "ADMIN");
		superAdmin = insertUser("super@test.com", "SUPER_ADMIN");
		otherSuperAdmin = insertUser("super2@test.com", "SUPER_ADMIN");
	}

	private UUID insertUser(String email, String role) {
		UUID id = UUID.randomUUID();
		jdbc.update("INSERT INTO users (id, email, first_name, last_name, passwd, role, stripe_subscription_status, created_at, modified_at) VALUES (?, ?, 'U', 'V', 'x', ?, 'active', now(), now())", id, email, role);
		return id;
	}

	private UUID insertCompany(UUID creator) {
		UUID id = UUID.randomUUID();
		jdbc.update("INSERT INTO companies (id, id_creator, name, created_at, modified_at) VALUES (?, ?, 'ACME', now(), now())", id, creator);
		jdbc.update("INSERT INTO main_contact_companies (id_company, email, first_name, last_name, created_at, modified_at) VALUES (?, 'c@acme.fr', 'C', 'D', now(), now())", id);
		return id;
	}

	private JsonNode body(String text) throws Exception {
		return objectMapper.readTree("{\"type\":\"doc\",\"content\":[{\"type\":\"paragraph\",\"content\":[{\"type\":\"text\",\"text\":\"" + text + "\"}]}]}");
	}

	private TemplateResponse create(UUID author, String name, TemplateStatus status, ContractType type, List<TemplateVariable> variables) throws Exception {
		return templateService.createTemplate(new CreateTemplateCommand(name, author, status, body("Texte {{client.nom}}"), type, variables));
	}

	private TemplateVariable text(String key) {
		return new TemplateVariable(key, null, VariableType.TEXT, false, null, null, null);
	}

	private UpdateTemplateCommand update(UUID id, UUID requester, TemplateStatus status, String name) {
		return new UpdateTemplateCommand(id, requester, name, status, null, null, null, false, null);
	}

	// ---------- Modèles partagés ----------

	@Test
	void aSuperAdminTemplateIsSharedButHiddenUntilPublished() throws Exception {
		TemplateResponse created = create(superAdmin, "Pack agence — NDA", null, ContractType.NDA, null);

		assertEquals(TemplateScope.GLOBAL, created.scope());
		assertEquals(TemplateStatus.DRAFT, created.status());
		assertTrue(created.editable());
		// Brouillon : invisible et inaccessible pour les autres
		assertTrue(templateService.getAllTemplates(user, null, null).isEmpty());
		assertThrows(AccessDeniedException.class, () -> templateService.findTemplateById(created.id(), user));

		templateService.updateTemplateById(update(created.id(), superAdmin, TemplateStatus.ACTIVE, null));

		List<TemplateResponse> visible = templateService.getAllTemplates(user, null, null);
		assertEquals(1, visible.size());
		assertEquals(TemplateScope.GLOBAL, visible.get(0).scope());
		assertFalse(visible.get(0).editable());
		FindTemplateResponse detail = templateService.findTemplateById(created.id(), user);
		assertFalse(detail.editable());
		assertEquals("Pack agence — NDA", detail.name());
	}

	@Test
	void sharedTemplatesAreReadOnlyForUsersAndAdminsAlike() throws Exception {
		TemplateResponse shared = create(superAdmin, "Modèle officiel", TemplateStatus.ACTIVE, null, null);

		for (UUID requester : List.of(user, admin)) {
			assertThrows(AccessDeniedException.class, () -> templateService.updateTemplateById(update(shared.id(), requester, null, "Piraté")));
			assertThrows(AccessDeniedException.class, () -> templateService.deleteTemplateById(shared.id(), requester));
			assertThrows(AccessDeniedException.class, () -> templateService.addVariable(shared.id(), requester, text("x")));
			assertThrows(AccessDeniedException.class, () -> templateService.replaceVariables(shared.id(), requester, List.of()));
			assertThrows(AccessDeniedException.class, () -> templateService.deleteVariable(shared.id(), requester, "client.nom"));
		}
		assertEquals("Modèle officiel", templateService.findTemplateById(shared.id(), user).name());
	}

	@Test
	void anySuperAdminCanManageSharedTemplatesOfAnotherSuperAdmin() throws Exception {
		TemplateResponse shared = create(superAdmin, "Modèle officiel", TemplateStatus.ACTIVE, null, null);

		FindTemplateResponse renamed = templateService.updateTemplateById(update(shared.id(), otherSuperAdmin, null, "Renommé"));
		assertEquals("Renommé", renamed.name());
		assertTrue(renamed.editable());

		templateService.deleteTemplateById(shared.id(), otherSuperAdmin);
		assertThrows(com.beyond.bycontract.template.domain.exception.TemplateNotFoundException.class, () -> templateService.findTemplateById(shared.id(), superAdmin));
	}

	@Test
	void anArchivedSharedTemplateDisappearsForUsers() throws Exception {
		TemplateResponse shared = create(superAdmin, "Modèle officiel", TemplateStatus.ACTIVE, null, null);
		assertEquals(1, templateService.getAllTemplates(user, null, null).size());

		templateService.updateTemplateById(update(shared.id(), superAdmin, TemplateStatus.ARCHIVED, null));

		assertTrue(templateService.getAllTemplates(user, null, null).isEmpty());
		assertThrows(AccessDeniedException.class, () -> templateService.findTemplateById(shared.id(), user));
	}

	@Test
	void templatesOfRegularUsersAndAdminsStayPrivate() throws Exception {
		TemplateResponse mine = create(user, "Mon modèle", TemplateStatus.ACTIVE, null, null);
		TemplateResponse adminOwn = create(admin, "Modèle admin", TemplateStatus.ACTIVE, null, null);

		assertEquals(TemplateScope.USER, mine.scope());
		assertEquals(TemplateScope.USER, adminOwn.scope());
		assertTrue(templateService.getAllTemplates(superAdmin, null, null).isEmpty());
		assertEquals(List.of("Mon modèle"), templateService.getAllTemplates(user, null, null).stream().map(TemplateResponse::name).toList());
		assertThrows(AccessDeniedException.class, () -> templateService.findTemplateById(mine.id(), admin));
	}

	@Test
	void theScopeFilterSeparatesMyTemplatesFromTheSharedOnes() throws Exception {
		create(user, "Mon modèle", TemplateStatus.ACTIVE, null, null);
		create(superAdmin, "Modèle officiel", TemplateStatus.ACTIVE, null, null);

		assertEquals(2, templateService.getAllTemplates(user, TemplateScope.ALL, null).size());
		assertEquals(List.of("Mon modèle"), templateService.getAllTemplates(user, TemplateScope.USER, null).stream().map(TemplateResponse::name).toList());
		assertEquals(List.of("Modèle officiel"), templateService.getAllTemplates(user, TemplateScope.GLOBAL, null).stream().map(TemplateResponse::name).toList());
		assertEquals(null, templateService.getAllTemplates(user, null, null).stream().filter(t -> t.name().equals("Mon modèle")).findFirst().orElseThrow().contractType());
	}

	@Test
	void aSharedTemplateCanBeUsedToCreateAContractButAnUnpublishedOneCannot() throws Exception {
		UUID company = insertCompany(user);
		TemplateResponse published = create(superAdmin, "Publié", TemplateStatus.ACTIVE, ContractType.SERVICE, null);
		TemplateResponse draft = create(superAdmin, "Brouillon", TemplateStatus.DRAFT, ContractType.SERVICE, null);

		assertDoesNotThrow(() -> contractService.create(contract(user, company, published.id())));
		assertThrows(AccessDeniedException.class, () -> contractService.create(contract(user, company, draft.id())));
	}

	private CreateContractCommand contract(UUID author, UUID company, UUID template) throws Exception {
		return new CreateContractCommand("Contrat", author, company, null, template, "t", body("x"), null, null,
				ContractType.SERVICE, ContractStatus.DRAFT, null, null, false, null, null);
	}

	// ---------- Type de contrat ----------

	@Test
	void templatesCarryAContractTypeAndCanBeFilteredByIt() throws Exception {
		create(user, "Prestation", TemplateStatus.ACTIVE, ContractType.SERVICE, null);
		create(user, "NDA", TemplateStatus.ACTIVE, ContractType.NDA, null);
		create(user, "Tous types", TemplateStatus.ACTIVE, null, null);
		entityManager.flush();
		entityManager.clear();

		assertEquals(List.of("Prestation", "Tous types"), templateService.getAllTemplates(user, null, ContractType.SERVICE).stream().map(TemplateResponse::name).sorted().toList());
		assertEquals(List.of("NDA", "Tous types"), templateService.getAllTemplates(user, null, ContractType.NDA).stream().map(TemplateResponse::name).sorted().toList());
		assertEquals(List.of("Tous types"), templateService.getAllTemplates(user, null, ContractType.LEASING).stream().map(TemplateResponse::name).toList());
		assertEquals(3, templateService.getAllTemplates(user, null, null).size());
	}

	@Test
	void theContractTypeCanBeChangedAndCleared() throws Exception {
		TemplateResponse template = create(user, "Prestation", TemplateStatus.ACTIVE, ContractType.SERVICE, null);

		FindTemplateResponse changed = templateService.updateTemplateById(new UpdateTemplateCommand(template.id(), user, null, null, null, null, ContractType.MAINTENANCE, false, null));
		assertEquals(ContractType.MAINTENANCE, changed.contractType());

		// Absent = inchangé
		assertEquals(ContractType.MAINTENANCE, templateService.updateTemplateById(update(template.id(), user, null, "Autre nom")).contractType());

		FindTemplateResponse cleared = templateService.updateTemplateById(new UpdateTemplateCommand(template.id(), user, null, null, null, null, null, true, null));
		assertNull(cleared.contractType());
		entityManager.flush();
		entityManager.clear();
		assertNull(templateService.findTemplateById(template.id(), user).contractType());
	}

	// ---------- Variables ----------

	@Test
	void variablesAreStoredWithTheTemplateAndReturnedNormalized() throws Exception {
		List<TemplateVariable> variables = List.of(
				new TemplateVariable("client.nom", " Nom du client ", VariableType.TEXT, true, null, "Raison sociale", null),
				new TemplateVariable("montant", null, VariableType.CURRENCY, false, "1500", null, null),
				new TemplateVariable("niveau", "Niveau de service", VariableType.SELECT, true, "Gold", null, List.of("Silver", "Gold")));

		TemplateResponse created = create(user, "SLA", TemplateStatus.ACTIVE, ContractType.SERVICE, variables);
		entityManager.flush();
		entityManager.clear();

		assertEquals(3, created.variableCount());
		FindTemplateResponse found = templateService.findTemplateById(created.id(), user);
		assertEquals(3, found.variables().size());
		assertEquals("Nom du client", found.variables().get(0).label());
		assertTrue(found.variables().get(0).required());
		// Sans libellé, la clé sert de libellé
		assertEquals("montant", found.variables().get(1).label());
		assertEquals(List.of("Silver", "Gold"), found.variables().get(2).options());
		assertEquals(List.of("montant", "niveau"), found.undefinedVariables().isEmpty() ? found.unusedVariables() : List.of());
	}

	@Test
	void variableDefinitionsAreValidated() throws Exception {
		assertThrows(IllegalArgumentException.class, () -> create(user, "x", null, null, List.of(text("1abc"))));
		assertThrows(IllegalArgumentException.class, () -> create(user, "x", null, null, List.of(text("a b"))));
		assertThrows(IllegalArgumentException.class, () -> create(user, "x", null, null, List.of(text("a"), text("A"))));
		assertThrows(IllegalArgumentException.class, () -> create(user, "x", null, null,
				List.of(new TemplateVariable("a", null, null, false, null, null, null))));
		assertThrows(IllegalArgumentException.class, () -> create(user, "x", null, null,
				List.of(new TemplateVariable("a", null, VariableType.SELECT, false, null, null, List.of()))));
		assertThrows(IllegalArgumentException.class, () -> create(user, "x", null, null,
				List.of(new TemplateVariable("a", null, VariableType.SELECT, false, "Autre", null, List.of("A", "B")))));
		assertThrows(IllegalArgumentException.class, () -> create(user, "x", null, null,
				List.of(new TemplateVariable("a", null, VariableType.TEXT, false, null, null, List.of("A")))));
		assertThrows(IllegalArgumentException.class, () -> create(user, "x", null, null,
				List.of(new TemplateVariable("a", null, VariableType.NUMBER, false, "abc", null, null))));
		assertThrows(IllegalArgumentException.class, () -> create(user, "x", null, null,
				List.of(new TemplateVariable("a", null, VariableType.DATE, false, "31/12/2026", null, null))));
		assertThrows(IllegalArgumentException.class, () -> create(user, "x", null, null,
				List.of(new TemplateVariable("a", null, VariableType.BOOLEAN, false, "oui", null, null))));

		List<TemplateVariable> tooMany = new ArrayList<>();
		for (int i = 0; i <= TemplateVariable.MAX_VARIABLES; i++) {
			tooMany.add(text("v" + i));
		}
		assertThrows(IllegalArgumentException.class, () -> create(user, "x", null, null, tooMany));

		assertDoesNotThrow(() -> create(user, "ok", null, null, List.of(
				new TemplateVariable("date.fin", null, VariableType.DATE, false, "2027-03-31", null, null),
				new TemplateVariable("actif", null, VariableType.BOOLEAN, false, "true", null, null))));
	}

	@Test
	void variablesCanBeAddedUpdatedAndDeletedOneByOne() throws Exception {
		TemplateResponse template = create(user, "SLA", TemplateStatus.ACTIVE, null, List.of(text("client.nom")));

		TemplateVariablesResponse added = templateService.addVariable(template.id(), user,
				new TemplateVariable("niveau", "Niveau", VariableType.SELECT, false, null, null, List.of("Silver", "Gold")));
		assertEquals(List.of("client.nom", "niveau"), added.variables().stream().map(TemplateVariable::key).toList());
		assertThrows(IllegalArgumentException.class, () -> templateService.addVariable(template.id(), user, text("NIVEAU")));

		TemplateVariablesResponse updated = templateService.updateVariable(template.id(), user, "niveau",
				new VariablePatch("Niveau de service", null, true, "Gold", "À choisir", List.of("Silver", "Gold", "Platinum")));
		TemplateVariable niveau = updated.variables().get(1);
		assertEquals("Niveau de service", niveau.label());
		assertTrue(niveau.required());
		assertEquals("Gold", niveau.defaultValue());
		assertEquals(List.of("Silver", "Gold", "Platinum"), niveau.options());
		assertEquals("niveau", niveau.key());

		// Changer de type supprime les options ; une chaîne vide efface la valeur par défaut
		TemplateVariable asText = templateService.updateVariable(template.id(), user, "niveau", new VariablePatch(null, VariableType.TEXT, null, "", null, null)).variables().get(1);
		assertEquals(VariableType.TEXT, asText.type());
		assertTrue(asText.options().isEmpty());
		assertNull(asText.defaultValue());

		// Une modification invalide n'est pas enregistrée
		assertThrows(IllegalArgumentException.class, () -> templateService.updateVariable(template.id(), user, "niveau", new VariablePatch(null, VariableType.SELECT, null, null, null, null)));
		assertEquals(VariableType.TEXT, templateService.getVariables(template.id(), user).variables().get(1).type());

		assertThrows(ResourceNotFoundException.class, () -> templateService.updateVariable(template.id(), user, "inconnue", new VariablePatch("x", null, null, null, null, null)));

		TemplateVariablesResponse afterDelete = templateService.deleteVariable(template.id(), user, "client.nom");
		assertEquals(List.of("niveau"), afterDelete.variables().stream().map(TemplateVariable::key).toList());
		assertThrows(ResourceNotFoundException.class, () -> templateService.deleteVariable(template.id(), user, "client.nom"));
	}

	@Test
	void theWholeListCanBeReplacedOrEmptiedAndTheLegacyFieldStillWorks() throws Exception {
		TemplateResponse template = create(user, "SLA", TemplateStatus.ACTIVE, null, List.of(text("a"), text("b")));

		TemplateVariablesResponse replaced = templateService.replaceVariables(template.id(), user, List.of(text("c")));
		assertEquals(List.of("c"), replaced.variables().stream().map(TemplateVariable::key).toList());

		// Sans variables dans la requête de modification, la liste est conservée
		FindTemplateResponse kept = templateService.updateTemplateById(update(template.id(), user, null, "Renommé"));
		assertEquals(1, kept.variables().size());
		// Avec variables : remplacement complet
		FindTemplateResponse replacedByPatch = templateService.updateTemplateById(new UpdateTemplateCommand(template.id(), user, null, null, null, "{\"legacy\":true}", null, false, List.of(text("x"), text("y"))));
		assertEquals(List.of("x", "y"), replacedByPatch.variables().stream().map(TemplateVariable::key).toList());
		assertEquals("{\"legacy\":true}", replacedByPatch.variablesDefinition());

		assertTrue(templateService.replaceVariables(template.id(), user, List.of()).variables().isEmpty());
	}

	@Test
	void usedAndDefinedVariablesAreCrossCheckedAgainstTheText() throws Exception {
		JsonNode text = body("Contrat avec {{client.nom}} signé le {{ date }} pour {{montant}}");
		TemplateResponse template = templateService.createTemplate(new CreateTemplateCommand("T", user, TemplateStatus.ACTIVE, text, null,
				List.of(text("client.nom"), text("inutilisee"))));

		TemplateVariablesResponse analysis = templateService.getVariables(template.id(), user);

		assertEquals(List.of("date", "montant"), analysis.undefinedVariables());
		assertEquals(List.of("inutilisee"), analysis.unusedVariables());
		assertEquals(analysis.undefinedVariables(), templateService.findTemplateById(template.id(), user).undefinedVariables());
	}

	@Test
	void usersCanReadTheVariablesOfASharedTemplateButNotOfAPrivateOne() throws Exception {
		TemplateResponse shared = create(superAdmin, "Officiel", TemplateStatus.ACTIVE, null, List.of(text("client.nom")));
		TemplateResponse privateOne = create(admin, "Privé", TemplateStatus.ACTIVE, null, List.of(text("x")));

		assertEquals(1, templateService.getVariables(shared.id(), user).variables().size());
		assertThrows(AccessDeniedException.class, () -> templateService.getVariables(privateOne.id(), user));
	}

	// ---------- Suppression ----------

	@Test
	void deletingATemplateKeepsItsContractsAndJustDetachesThem() throws Exception {
		UUID company = insertCompany(user);
		TemplateResponse global = create(superAdmin, "Officiel", TemplateStatus.ACTIVE, ContractType.SERVICE, null);
		var created = contractService.create(contract(user, company, global.id()));
		entityManager.flush();
		assertEquals(global.id(), jdbc.queryForObject("SELECT id_template FROM contracts WHERE id = ?", UUID.class, created.id()));

		templateService.deleteTemplateById(global.id(), superAdmin);
		entityManager.flush();

		assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM contracts WHERE id = ?", Integer.class, created.id()));
		assertNull(jdbc.queryForObject("SELECT id_template FROM contracts WHERE id = ?", UUID.class, created.id()));
		assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM templates WHERE id = ?", Integer.class, global.id()));
	}

	@Test
	void superAdminsSeeEveryGlobalTemplateWhateverItsStatusWhileOthersOnlySeePublishedOnes() throws Exception {
		TemplateResponse draft = create(superAdmin, "Brouillon", TemplateStatus.DRAFT, null, null);
		TemplateResponse archived = create(superAdmin, "Archivé", TemplateStatus.ARCHIVED, null, null);
		create(superAdmin, "Publié", TemplateStatus.ACTIVE, null, null);
		create(user, "Privé", TemplateStatus.DRAFT, null, null);

		assertEquals(List.of("Archivé", "Brouillon", "Publié"),
				templateService.getAllTemplates(otherSuperAdmin, TemplateScope.GLOBAL, null).stream().map(TemplateResponse::name).toList());
		assertEquals(List.of("Publié"), templateService.getAllTemplates(user, TemplateScope.GLOBAL, null).stream().map(TemplateResponse::name).toList());
		assertEquals(List.of("Publié"), templateService.getAllTemplates(admin, TemplateScope.GLOBAL, null).stream().map(TemplateResponse::name).toList());

		// Un SUPER_ADMIN peut ouvrir et gérer le brouillon d'un autre SUPER_ADMIN, mais jamais un modèle privé d'un utilisateur
		assertEquals("Brouillon", templateService.findTemplateById(draft.id(), otherSuperAdmin).name());
		assertEquals("Archivé", templateService.findTemplateById(archived.id(), otherSuperAdmin).name());
		assertTrue(templateService.getAllTemplates(otherSuperAdmin, TemplateScope.USER, null).isEmpty());
		assertEquals(List.of("Privé", "Publié"), templateService.getAllTemplates(user, TemplateScope.ALL, null).stream().map(TemplateResponse::name).toList());
	}
}