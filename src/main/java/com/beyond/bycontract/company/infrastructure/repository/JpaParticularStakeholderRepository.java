package com.beyond.bycontract.company.infrastructure.repository;

import com.beyond.bycontract.company.infrastructure.entity.CompanyEntity;
import com.beyond.bycontract.company.infrastructure.entity.ParticularStakeholderEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface JpaParticularStakeholderRepository extends JpaRepository<ParticularStakeholderEntity, UUID> {
    // Unicité des emails limitée aux tiers du même utilisateur (multi-tenant) ; insensible à la casse
    @Query("SELECT COUNT(p) > 0 FROM ParticularStakeholderEntity p WHERE p.creator.id = :idCreator AND LOWER(p.email) = LOWER(:email)")
    boolean existsByCreatorAndEmail(@Param("idCreator") UUID idCreator, @Param("email") String email);

    @Query("SELECT COUNT(p) > 0 FROM ParticularStakeholderEntity p WHERE p.creator.id = :idCreator AND LOWER(p.email) = LOWER(:email) AND p.id <> :excludedId")
    boolean existsByCreatorAndEmailExcluding(@Param("idCreator") UUID idCreator, @Param("email") String email, @Param("excludedId") UUID excludedId);

    @Query("SELECT p FROM ParticularStakeholderEntity p WHERE p.creator.id = :idCreator")
    List<ParticularStakeholderEntity> findAllByIdCreator(UUID idCreator);
}
