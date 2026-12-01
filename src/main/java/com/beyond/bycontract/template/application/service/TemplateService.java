package com.beyond.bycontract.template.application.service;

import com.beyond.bycontract.contract.domain.model.ContractType;
import com.beyond.bycontract.template.application.dto.CreateTemplateCommand;
import com.beyond.bycontract.template.application.dto.FindTemplateResponse;
import com.beyond.bycontract.template.application.dto.TemplateResponse;
import com.beyond.bycontract.template.application.dto.TemplateVariablesResponse;
import com.beyond.bycontract.template.application.dto.UpdateTemplateCommand;
import com.beyond.bycontract.template.domain.exception.TemplateNotFoundException;
import com.beyond.bycontract.template.domain.model.Template;
import com.beyond.bycontract.template.domain.model.TemplateScope;
import com.beyond.bycontract.template.domain.model.TemplateVariable;
import com.beyond.bycontract.template.domain.model.VariableType;
import com.beyond.bycontract.template.domain.repository.TemplateRepository;
import com.beyond.bycontract.template.domain.service.TemplateVariableAnalyzer;
import com.beyond.bycontract.user.domain.exception.UserNotFoundException;
import com.beyond.bycontract.user.domain.model.User;
import com.beyond.bycontract.user.domain.model.UserRole;
import com.beyond.bycontract.user.domain.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Modèles de contrat. Un modèle créé par un SUPER_ADMIN est partagé : tous les utilisateurs le voient et peuvent l'utiliser
 * dès qu'il est publié (ACTIVE), mais seuls les SUPER_ADMIN peuvent le modifier. Les autres modèles restent privés à leur auteur.
 */
@Service
@RequiredArgsConstructor
public class TemplateService {

	// Modification partielle d'une variable : null = inchangé ; une chaîne vide efface defaultValue ou description
	public record VariablePatch(String label, VariableType type, Boolean required, String defaultValue, String description, List<String> options) {}

	private final TemplateRepository repository;
	private final UserRepository userRepository;

	@Transactional
	public TemplateResponse createTemplate(CreateTemplateCommand command) {
		User author = loadUser(command.idAuthor());

		Template template = Template.create(
				command.name(),
				command.status(),
				command.body(),
				command.idAuthor(),
				command.contractType(),
				command.variables(),
				author.getRole() == UserRole.SUPER_ADMIN
		);
		Template saved = repository.createTemplate(template);
		return toResponse(saved, author, isSuperAdmin(author));
	}

	@Transactional(readOnly = true)
	public List<TemplateResponse> getAllTemplates(UUID idRequester, TemplateScope scope, ContractType contractType) {
		User requester = loadUser(idRequester);
		boolean superAdmin = isSuperAdmin(requester);
		TemplateScope effectiveScope = scope == null ? TemplateScope.ALL : scope;

		// Un SUPER_ADMIN voit tous les modèles globaux, y compris brouillons et archivés ; les autres seulement les publiés
		List<Template> templates = repository.getVisibleTemplates(idRequester, superAdmin).stream()
				.filter(template -> switch (effectiveScope) {
					case ALL -> true;
					case USER -> !template.isShared();
					case GLOBAL -> template.isShared();
				})
				// Un modèle sans type convient à tous les contrats
				.filter(template -> contractType == null || template.getContractType() == null || template.getContractType() == contractType)
				.toList();

		Set<UUID> idAuthors = templates.stream().map(Template::getIdAuthor).collect(Collectors.toSet());
		Map<UUID, User> authors = userRepository.getUsersByIds(idAuthors).stream().collect(Collectors.toMap(User::getId, Function.identity()));

		return templates.stream()
				.map(template -> toResponse(template, authors.get(template.getIdAuthor()), superAdmin, idRequester))
				.toList();
	}

	@Transactional(readOnly = true)
	public FindTemplateResponse findTemplateById(UUID id, UUID idRequester) {
		Template template = load(id);
		assertReadable(template, idRequester);
		return toFindResponse(template, idRequester);
	}

	@Transactional
	public FindTemplateResponse updateTemplateById(UpdateTemplateCommand command) {
		Template template = loadManageable(command.idTemplate(), command.idRequester());

		template.update(command.name(), command.status(), command.body(), command.variablesDefinition(),
				command.contractType(), command.clearContractType(), command.variables());

		return toFindResponse(repository.updateTemplate(template), command.idRequester());
	}

	@Transactional
	public void deleteTemplateById(UUID idTemplate, UUID idRequester) {
		loadManageable(idTemplate, idRequester);

		// Les contrats déjà créés à partir du modèle sont conservés ; ils perdent seulement leur référence (idTemplate = null)
		repository.detachFromContracts(idTemplate);
		repository.deleteTemplateById(idTemplate);
	}

	// ---------- Variables ----------

	@Transactional(readOnly = true)
	public TemplateVariablesResponse getVariables(UUID idTemplate, UUID idRequester) {
		Template template = load(idTemplate);
		assertReadable(template, idRequester);
		return variablesResponse(template);
	}

	/** Remplace toute la liste. Une liste vide supprime toutes les variables. */
	@Transactional
	public TemplateVariablesResponse replaceVariables(UUID idTemplate, UUID idRequester, List<TemplateVariable> variables) {
		Template template = loadManageable(idTemplate, idRequester);
		template.replaceVariables(variables);
		return variablesResponse(repository.updateTemplate(template));
	}

	@Transactional
	public TemplateVariablesResponse addVariable(UUID idTemplate, UUID idRequester, TemplateVariable variable) {
		Template template = loadManageable(idTemplate, idRequester);
		List<TemplateVariable> variables = new ArrayList<>(template.getVariables());
		variables.add(variable);
		template.replaceVariables(variables);
		return variablesResponse(repository.updateTemplate(template));
	}

	/** La clé ne change pas : le texte du modèle y fait référence. Pour la renommer, supprimez puis recréez la variable. */
	@Transactional
	public TemplateVariablesResponse updateVariable(UUID idTemplate, UUID idRequester, String key, VariablePatch patch) {
		Template template = loadManageable(idTemplate, idRequester);
		List<TemplateVariable> variables = new ArrayList<>(template.getVariables());

		int index = indexOf(variables, key);
		TemplateVariable current = variables.get(index);
		VariableType type = patch.type() != null ? patch.type() : current.type();

		List<String> options = patch.options() != null ? patch.options() : current.options();
		// Quitter le type SELECT supprime ses options
		if (patch.options() == null && type != VariableType.SELECT) {
			options = List.of();
		}

		variables.set(index, new TemplateVariable(
				current.key(),
				patch.label() != null ? patch.label() : current.label(),
				type,
				patch.required() != null ? patch.required() : current.required(),
				patch.defaultValue() != null ? patch.defaultValue() : current.defaultValue(),
				patch.description() != null ? patch.description() : current.description(),
				options
		));
		template.replaceVariables(variables);
		return variablesResponse(repository.updateTemplate(template));
	}

	@Transactional
	public TemplateVariablesResponse deleteVariable(UUID idTemplate, UUID idRequester, String key) {
		Template template = loadManageable(idTemplate, idRequester);
		List<TemplateVariable> variables = new ArrayList<>(template.getVariables());
		variables.remove(indexOf(variables, key));
		template.replaceVariables(variables);
		return variablesResponse(repository.updateTemplate(template));
	}

	private int indexOf(List<TemplateVariable> variables, String key) {
		for (int i = 0; i < variables.size(); i++) {
			if (variables.get(i).key().equalsIgnoreCase(key)) {
				return i;
			}
		}
		throw new com.beyond.bycontract.shared.exception.ResourceNotFoundException("Variable introuvable : " + key);
	}

	// ---------- Utilitaires ----------

	private Template load(UUID id) {
		return repository.findTemplateById(id).orElseThrow(() -> new TemplateNotFoundException(id));
	}

	// Modifier ou supprimer : l'auteur, ou un SUPER_ADMIN pour un modèle partagé
	private Template loadManageable(UUID id, UUID idRequester) {
		Template template = load(id);
		User requester = loadUser(idRequester);
		if (!template.isManageableBy(idRequester, isSuperAdmin(requester))) {
			throw new AccessDeniedException(template.isShared()
					? "Les modèles fournis par BYCONTRACT ne peuvent pas être modifiés."
					: "Vous n'êtes pas autorisé à effectuer cette opération.");
		}
		return template;
	}

	private void assertReadable(Template template, UUID idRequester) {
		if (!template.isUsableBy(idRequester, isSuperAdmin(loadUser(idRequester)))) {
			throw new AccessDeniedException("Vous n'êtes pas autorisé à consulter ce modèle.");
		}
	}

	private static TemplateScope scopeOf(Template template) {
		return template.isShared() ? TemplateScope.GLOBAL : TemplateScope.USER;
	}

	private User loadUser(UUID id) {
		return userRepository.getUserById(id).orElseThrow(() -> new UserNotFoundException(id));
	}

	private static boolean isSuperAdmin(User user) {
		return user.getRole() == UserRole.SUPER_ADMIN;
	}

	private TemplateVariablesResponse variablesResponse(Template template) {
		return new TemplateVariablesResponse(
				template.getVariables(),
				TemplateVariableAnalyzer.undefined(template.getBody(), template.getVariables()),
				TemplateVariableAnalyzer.unused(template.getBody(), template.getVariables())
		);
	}

	private TemplateResponse toResponse(Template template, User author, boolean requesterIsSuperAdmin) {
		return toResponse(template, author, requesterIsSuperAdmin, author.getId());
	}

	private TemplateResponse toResponse(Template template, User author, boolean requesterIsSuperAdmin, UUID idRequester) {
		return new TemplateResponse(
				template.getId(),
				template.getName(),
				new TemplateResponse.AuthorDto(author.getId(), author.getFirstName(), author.getLastName()),
				template.getStatus(),
				template.getContractType(),
				scopeOf(template),
				template.isManageableBy(idRequester, requesterIsSuperAdmin),
				template.getVariables().size(),
				template.getCreatedAt(),
				template.getModifiedAt()
		);
	}

	private FindTemplateResponse toFindResponse(Template template, UUID idRequester) {
		User author = loadUser(template.getIdAuthor());
		User requester = loadUser(idRequester);

		return new FindTemplateResponse(
				template.getId(),
				template.getName(),
				new FindTemplateResponse.AuthorDto(author.getId(), author.getFirstName(), author.getLastName()),
				template.getStatus(),
				template.getContractType(),
				scopeOf(template),
				template.isManageableBy(idRequester, isSuperAdmin(requester)),
				template.getBody(),
				template.getVariablesDefinition(),
				template.getVariables(),
				TemplateVariableAnalyzer.undefined(template.getBody(), template.getVariables()),
				TemplateVariableAnalyzer.unused(template.getBody(), template.getVariables()),
				template.getCreatedAt(),
				template.getModifiedAt()
		);
	}
}
