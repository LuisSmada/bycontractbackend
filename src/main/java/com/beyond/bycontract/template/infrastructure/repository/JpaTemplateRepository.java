package com.beyond.bycontract.template.infrastructure.repository;

import com.beyond.bycontract.template.domain.model.TemplateStatus;
import com.beyond.bycontract.template.infrastructure.entity.TemplateEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface JpaTemplateRepository extends JpaRepository<TemplateEntity, UUID> {

	// Les modèles de l'utilisateur, plus les modèles globaux publiés ; tous les modèles globaux si allGlobal (SUPER_ADMIN)
	@Query("SELECT t FROM TemplateEntity t WHERE t.user.id = :idUser OR (t.shared = true AND (:allGlobal = true OR t.status = :published)) ORDER BY t.name")
	List<TemplateEntity> findVisible(@Param("idUser") UUID idUser, @Param("allGlobal") boolean allGlobal, @Param("published") TemplateStatus published);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("UPDATE ContractEntity c SET c.template = NULL WHERE c.template.id = :idTemplate")
	void detachFromContracts(@Param("idTemplate") UUID idTemplate);
}
