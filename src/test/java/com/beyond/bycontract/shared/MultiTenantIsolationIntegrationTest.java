package com.beyond.bycontract.shared;

import com.beyond.bycontract.company.application.dto.CreateCompanyCommand;
import com.beyond.bycontract.company.application.dto.CreateParticularStakeholderCommand;
import com.beyond.bycontract.company.application.dto.UpdateCompanyCommand;
import com.beyond.bycontract.company.application.dto.UpdateParticularStakeholderCommand;
import com.beyond.bycontract.company.application.service.CompanyService;
import com.beyond.bycontract.company.application.service.ParticularStakeholderService;
import com.beyond.bycontract.company.domain.exception.SiretAlreadyExistsException;
import com.beyond.bycontract.contract.application.dto.CreateContractCommand;
import com.beyond.bycontract.contract.application.service.ContractService;
import com.beyond.bycontract.contract.domain.model.ContractStatus;
import com.beyond.bycontract.contract.domain.model.ContractType;
import com.beyond.bycontract.shared.exception.ConflictException;
import com.beyond.bycontract.template.application.dto.CreateTemplateCommand;
import com.beyond.bycontract.template.application.service.TemplateService;
import com.beyond.bycontract.template.domain.model.TemplateStatus;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@Transactional
class MultiTenantIsolationIntegrationTest {

	@Autowired
	private ParticularStakeholderService stakeholderService;
	@Autowired
	private CompanyService companyService;
	@Autowired
	private TemplateService templateService;
	@Autowired
	private ContractService contractService;
	@Autowired
	private JdbcTemplate jdbc;

	private UUID userA;
	private UUID userB;

	@BeforeEach
	void seed() {
		userA = insertUser("a@test.com");
		userB = insertUser("b@test.com");
	}

	private UUID insertUser(String email) {
		UUID id = UUID.randomUUID();
		jdbc.update("INSERT INTO users (id, email, first_name, last_name, passwd, role, stripe_subscription_status, created_at, modified_at) VALUES (?, ?, 'U', 'V', 'x', 'USER', 'active', now(), now())", id, email);
		return id;
	}

	private CreateParticularStakeholderCommand stakeholder(UUID owner, String email) {
		return new CreateParticularStakeholderCommand(owner, "Jean", "Martin", email, null, null);
	}

	private CreateCompanyCommand company(UUID owner, String siret) {
		return new CreateCompanyCommand("ACME", owner, siret, "1 rue X",
				new CreateCompanyCommand.ContactCommand("C", "D", "c@acme.fr", null));
	}

	private CreateContractCommand contractCommand(UUID author, UUID company, UUID stakeholder, UUID template) {
		return new CreateContractCommand("Contrat", author, company, stakeholder, template, "t",
				new ObjectMapper().createObjectNode(), null, null, ContractType.SERVICE, ContractStatus.DRAFT,
				null, null, false, null, null);
	}

	@Test
	void sameStakeholderEmailIsAllowedForDifferentUsersButNotForTheSameUser() {
		stakeholderService.create(stakeholder(userA, "jean@client.fr"));

		assertDoesNotThrow(() -> stakeholderService.create(stakeholder(userB, "jean@client.fr")));
		assertThrows(ConflictException.class, () -> stakeholderService.create(stakeholder(userA, "JEAN@client.fr")));
	}

	@Test
	void stakeholderEmailUpdateOnlyCollidesWithOwnStakeholders() {
		stakeholderService.create(stakeholder(userB, "shared@client.fr"));
		var first = stakeholderService.create(stakeholder(userA, "one@client.fr"));
		var second = stakeholderService.create(stakeholder(userA, "two@client.fr"));

		assertDoesNotThrow(() -> stakeholderService.updateById(first.id(), userA,
				new UpdateParticularStakeholderCommand(null, null, "shared@client.fr", null, null)));
		assertThrows(ConflictException.class, () -> stakeholderService.updateById(second.id(), userA,
				new UpdateParticularStakeholderCommand(null, null, "shared@client.fr", null, null)));
		// Garder son propre email n'est pas un conflit
		assertDoesNotThrow(() -> stakeholderService.updateById(second.id(), userA,
				new UpdateParticularStakeholderCommand("Paul", null, "two@client.fr", null, null)));
	}

	@Test
	void sameSiretIsAllowedForDifferentUsersButNotForTheSameUser() {
		companyService.create(company(userA, "12345678901234"));

		assertDoesNotThrow(() -> companyService.create(company(userB, "12345678901234")));
		assertThrows(SiretAlreadyExistsException.class, () -> companyService.create(company(userA, "12345678901234")));
	}

	@Test
	void siretUpdateCollidesOnlyWithOwnCompanies() {
		companyService.create(company(userB, "11111111111111"));
		var mine = companyService.create(company(userA, "22222222222222"));
		companyService.create(company(userA, "33333333333333"));

		assertDoesNotThrow(() -> companyService.updateCompanyById(
				new UpdateCompanyCommand(mine.id(), userA, null, "11111111111111", null, null)));
		assertThrows(SiretAlreadyExistsException.class, () -> companyService.updateCompanyById(
				new UpdateCompanyCommand(mine.id(), userA, null, "33333333333333", null, null)));
	}

	@Test
	void templatesAreNotVisibleToOtherUsers() {
		var template = templateService.createTemplate(new CreateTemplateCommand(
				"NDA", userA, TemplateStatus.ACTIVE, new ObjectMapper().createObjectNode(), null, null));

		assertEquals(1, templateService.getAllTemplates(userA, null, null).size());
		assertTrue(templateService.getAllTemplates(userB, null, null).isEmpty());
		assertThrows(AccessDeniedException.class, () -> templateService.findTemplateById(template.id(), userB));
		assertNotNull(templateService.findTemplateById(template.id(), userA));
	}

	@Test
	void everyContractTypeCanBePersisted() {
		UUID owner = insertUser("types@test.com");
		UUID company = UUID.randomUUID();
		jdbc.update("INSERT INTO companies (id, id_creator, name, created_at, modified_at) VALUES (?, ?, 'ACME', now(), now())", company, owner);
		for (ContractType type : ContractType.values()) {
			assertDoesNotThrow(() -> jdbc.update("""
					INSERT INTO contracts (id, name, contract_type, contract_status, id_company, id_author, archived, version, created_at, modified_at)
					VALUES (?, 'c', ?, 'DRAFT', ?, ?, false, 0, now(), now())
					""", UUID.randomUUID(), type.name(), company, owner), type.name());
		}
	}

	@Test
	void contractCannotBeCreatedFromAnotherUsersTemplate() {
		var template = templateService.createTemplate(new CreateTemplateCommand(
				"NDA", userA, TemplateStatus.ACTIVE, new ObjectMapper().createObjectNode(), null, null));

		assertThrows(AccessDeniedException.class,
				() -> contractService.create(contractCommand(userB, null, null, template.id())));
	}

	@Test
	void contractCannotLinkAnotherUsersStakeholderEvenWhenACompanyIsAlsoGiven() {
		var ownCompany = companyService.create(company(userB, "44444444444444"));
		var foreignStakeholder = stakeholderService.create(stakeholder(userA, "x@client.fr"));

		assertThrows(AccessDeniedException.class,
				() -> contractService.create(contractCommand(userB, ownCompany.id(), foreignStakeholder.id(), null)));
	}
}
