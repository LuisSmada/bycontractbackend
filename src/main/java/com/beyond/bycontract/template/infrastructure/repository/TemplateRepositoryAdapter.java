package com.beyond.bycontract.template.infrastructure.repository;

import com.beyond.bycontract.template.domain.exception.TemplateNotFoundException;
import com.beyond.bycontract.template.domain.model.Template;
import com.beyond.bycontract.template.domain.model.TemplateStatus;
import com.beyond.bycontract.template.domain.repository.TemplateRepository;
import com.beyond.bycontract.template.infrastructure.entity.TemplateEntity;
import com.beyond.bycontract.template.infrastructure.mapper.TemplatePersistenceMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class TemplateRepositoryAdapter implements TemplateRepository {

	private final JpaTemplateRepository repository;
	private final TemplatePersistenceMapper mapper;

	@Override
	public Template createTemplate(Template template) {
		TemplateEntity entity = repository.save(mapper.domainToEntity(template));
		return mapper.entityToDomain(entity);
	}

	@Override
	public List<Template> getVisibleTemplates(UUID idUser, boolean allGlobal) {
		return repository.findVisible(idUser, allGlobal, TemplateStatus.ACTIVE).stream().map(mapper::entityToDomain).toList();
	}

	@Override
	public void detachFromContracts(UUID idTemplate) {
		repository.detachFromContracts(idTemplate);
	}

	@Override
	public Optional<Template> findTemplateById(UUID id) {
		return repository.findById(id).map(mapper::entityToDomain);
	}

	@Override
	public Template updateTemplate(Template template) {
		TemplateEntity existingEntity = repository.findById(template.getId())
				.orElseThrow(() -> new TemplateNotFoundException(template.getId()));

		mapper.updateEntityFromDomain(template, existingEntity);

		TemplateEntity savedEntity = repository.save(existingEntity);
		return mapper.entityToDomain(savedEntity);
	}

	@Override
	public void deleteTemplateById(UUID id) {
		repository.deleteById(id);
	}
}
