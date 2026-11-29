package com.beyond.bycontract.company.infrastructure.repository;

import com.beyond.bycontract.company.infrastructure.entity.CompanyEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JpaCompanyRepository extends JpaRepository<CompanyEntity, UUID> {
	// Unicité du SIRET limitée aux entreprises du même utilisateur (multi-tenant)
	@Query("SELECT COUNT(c) > 0 FROM CompanyEntity c WHERE c.creator.id = :idCreator AND c.siret = :siret")
	boolean existsByCreatorAndSiret(@Param("idCreator") UUID idCreator, @Param("siret") String siret);

	@Query("SELECT COUNT(c) > 0 FROM CompanyEntity c WHERE c.creator.id = :idCreator AND c.siret = :siret AND c.id <> :excludedId")
	boolean existsByCreatorAndSiretExcluding(@Param("idCreator") UUID idCreator, @Param("siret") String siret, @Param("excludedId") UUID excludedId);

	// Spring Data génère : SELECT * FROM companies WHERE id_creator = ?
	@Query("SELECT c FROM CompanyEntity c WHERE c.creator.id = :idCreator")
	List<CompanyEntity> findAllByIdCreator(UUID idCreator);
}
