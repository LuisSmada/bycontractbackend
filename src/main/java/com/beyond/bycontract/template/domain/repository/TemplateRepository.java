package com.beyond.bycontract.template.domain.repository;

import com.beyond.bycontract.template.domain.model.Template;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TemplateRepository {

	Template createTemplate(Template template);
	// Les modèles de l'utilisateur et les modèles globaux publiés ; tous les modèles globaux si allGlobal (SUPER_ADMIN)
	List<Template> getVisibleTemplates(UUID idUser, boolean allGlobal);

	// Les contrats créés à partir du modèle perdent simplement leur référence (idTemplate = null)
	void detachFromContracts(UUID idTemplate);
	Optional<Template> findTemplateById(UUID id);
	Template updateTemplate(Template template);
	void deleteTemplateById(UUID id);
}
