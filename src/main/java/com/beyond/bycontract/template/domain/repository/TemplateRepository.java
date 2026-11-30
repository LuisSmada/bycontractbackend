package com.beyond.bycontract.template.domain.repository;

import com.beyond.bycontract.template.domain.model.Template;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TemplateRepository {

	Template createTemplate(Template template);
	// Les modèles de l'utilisateur et les modèles partagés publiés des autres
	List<Template> getVisibleTemplates(UUID idUser);

	long countContractsUsing(UUID idTemplate);
	Optional<Template> findTemplateById(UUID id);
	Template updateTemplate(Template template);
	void deleteTemplateById(UUID id);
}
