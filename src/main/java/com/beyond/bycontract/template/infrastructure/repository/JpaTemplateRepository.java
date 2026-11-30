package com.beyond.bycontract.template.infrastructure.repository;

import com.beyond.bycontract.template.domain.model.TemplateStatus;
import com.beyond.bycontract.template.infrastructure.entity.TemplateEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface JpaTemplateRepository extends JpaRepository<TemplateEntity, UUID> {

	// Les modèles de l'utilisateur, plus les modèles partagés publiés (ACTIVE) des autres
	@Query("SELECT t FROM TemplateEntity t WHERE t.user.id = :idUser OR (t.shared = true AND t.status = :published) ORDER BY t.name")
	List<TemplateEntity> findVisible(@Param("idUser") UUID idUser, @Param("published") TemplateStatus published);

	@Query("SELECT COUNT(c) FROM ContractEntity c WHERE c.template.id = :idTemplate")
	long countContractsUsing(@Param("idTemplate") UUID idTemplate);
}
