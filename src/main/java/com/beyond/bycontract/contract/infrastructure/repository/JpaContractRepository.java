package com.beyond.bycontract.contract.infrastructure.repository;

import com.beyond.bycontract.contract.domain.model.ContractStatus;
import com.beyond.bycontract.contract.infrastructure.entity.ContractEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public interface JpaContractRepository extends JpaRepository<ContractEntity, UUID> {

    // Entrée en vigueur (SIGNED -> ACTIVE)
    List<ContractEntity> findByContractStatusAndEffectiveDateLessThanEqual(ContractStatus status, LocalDate thresholdDate);

    // Expiration (ACTIVE -> EXPIRED) : date de fin dépassée et pas de reconduction automatique
    @Query("""
            SELECT c FROM ContractEntity c
            WHERE c.contractStatus = :status
              AND c.expirationDate < :today
              AND (c.autoRenew IS NULL OR c.autoRenew = false)
            """)
    List<ContractEntity> findExpiredWithoutAutoRenew(@Param("status") ContractStatus status, @Param("today") LocalDate today);

    @Query("SELECT c FROM ContractEntity c WHERE c.author.id = :idCreator")
    List<ContractEntity> findAllByIdCreator(@Param("idCreator") UUID idCreator);

    // Reconduction tacite à rattraper : actif, reconduit automatiquement, durée connue, date de fin dépassée
    @Query("""
            SELECT c.id FROM ContractEntity c
            WHERE c.contractStatus = :status
              AND c.autoRenew = true
              AND c.renewalPeriodMonths IS NOT NULL
              AND c.expirationDate < :today
            """)
    List<UUID> findIdsToRenew(@Param("status") ContractStatus status, @Param("today") LocalDate today);
}
