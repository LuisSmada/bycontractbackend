package com.beyond.bycontract.template.presentation;

import com.beyond.bycontract.contract.domain.model.ContractType;
import com.beyond.bycontract.shared.utils.CustomUserDetails;
import com.beyond.bycontract.template.application.dto.FindTemplateResponse;
import com.beyond.bycontract.template.application.dto.TemplateResponse;
import com.beyond.bycontract.template.application.dto.TemplateVariablesResponse;
import com.beyond.bycontract.template.application.service.TemplateService;
import com.beyond.bycontract.template.domain.model.TemplateScope;
import com.beyond.bycontract.template.domain.model.TemplateVariable;
import com.beyond.bycontract.template.presentation.dto.CreateTemplateRequest;
import com.beyond.bycontract.template.presentation.dto.ReplaceTemplateVariablesRequest;
import com.beyond.bycontract.template.presentation.dto.UpdateTemplateRequest;
import com.beyond.bycontract.template.presentation.dto.UpdateTemplateVariableRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;


@RestController
@RequestMapping("/api/v1/templates")
public class TemplateController {
	private final TemplateService service;

	@Autowired
	public TemplateController(TemplateService service) {
		this.service = service;
	}

	@PostMapping
	@ResponseStatus(HttpStatus.CREATED)
	public TemplateResponse createTemplate(@Valid @RequestBody CreateTemplateRequest request, @AuthenticationPrincipal CustomUserDetails currentUser) {
		return service.createTemplate(request.toCommand(currentUser.getId()));
	}

	// scope : ALL (défaut), MINE ou SHARED. contractType : renvoie les modèles de ce type et ceux sans type (valables pour tous)
	@GetMapping
	@ResponseStatus(HttpStatus.OK)
	public List<TemplateResponse> getAllTemplates(
			@RequestParam(required = false) TemplateScope scope,
			@RequestParam(required = false) ContractType contractType,
			@AuthenticationPrincipal CustomUserDetails currentUser
	) {
		return service.getAllTemplates(currentUser.getId(), scope, contractType);
	}

	@GetMapping("{id}")
	@ResponseStatus(HttpStatus.OK)
	public FindTemplateResponse findTemplateById(@PathVariable UUID id, @AuthenticationPrincipal CustomUserDetails currentUser) {
		return service.findTemplateById(id, currentUser.getId());
	}

	@PatchMapping("/{id}")
	public ResponseEntity<FindTemplateResponse> updateTemplate(
			@PathVariable UUID id,
			@AuthenticationPrincipal CustomUserDetails currentUser,
			@Valid @RequestBody UpdateTemplateRequest request
	) {
		return ResponseEntity.ok(
				service.updateTemplateById(request.toCommand(id, currentUser.getId()))
		);
	}

	@DeleteMapping("/{id}")
	public ResponseEntity<Void> deleteTemplate(@PathVariable UUID id, @AuthenticationPrincipal CustomUserDetails currentUser
	) {
		service.deleteTemplateById(id, currentUser.getId());
		return ResponseEntity.noContent().build();
	}

	// ---------- Variables du modèle ----------

	@GetMapping("/{id}/variables")
	public TemplateVariablesResponse getVariables(@PathVariable UUID id, @AuthenticationPrincipal CustomUserDetails currentUser) {
		return service.getVariables(id, currentUser.getId());
	}

	// Remplace toute la liste
	@PutMapping("/{id}/variables")
	public TemplateVariablesResponse replaceVariables(
			@PathVariable UUID id,
			@Valid @RequestBody ReplaceTemplateVariablesRequest request,
			@AuthenticationPrincipal CustomUserDetails currentUser
	) {
		return service.replaceVariables(id, currentUser.getId(), request.variables());
	}

	@PostMapping("/{id}/variables")
	@ResponseStatus(HttpStatus.CREATED)
	public TemplateVariablesResponse addVariable(
			@PathVariable UUID id,
			@RequestBody TemplateVariable variable,
			@AuthenticationPrincipal CustomUserDetails currentUser
	) {
		return service.addVariable(id, currentUser.getId(), variable);
	}

	@PatchMapping("/{id}/variables/{key}")
	public TemplateVariablesResponse updateVariable(
			@PathVariable UUID id,
			@PathVariable String key,
			@Valid @RequestBody UpdateTemplateVariableRequest request,
			@AuthenticationPrincipal CustomUserDetails currentUser
	) {
		return service.updateVariable(id, currentUser.getId(), key, request.toPatch());
	}

	@DeleteMapping("/{id}/variables/{key}")
	public TemplateVariablesResponse deleteVariable(
			@PathVariable UUID id,
			@PathVariable String key,
			@AuthenticationPrincipal CustomUserDetails currentUser
	) {
		return service.deleteVariable(id, currentUser.getId(), key);
	}
}
