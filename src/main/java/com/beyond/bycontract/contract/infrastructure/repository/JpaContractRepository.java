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

    // Expiration (ACTIVE -> EXPIRED) : date de fin dépassée et pas de reconduction (automatique absente, ou non-reconduction notifiée)
    @Query("""
            SELECT c FROM ContractEntity c
            WHERE c.contractStatus = :status
              AND c.expirationDate < :today
              AND (c.autoRenew IS NULL OR c.autoRenew = false OR c.nonRenewalNotifiedAt IS NOT NULL)
            """)
    List<ContractEntity> findExpiredWithoutAutoRenew(@Param("status") ContractStatus status, @Param("today") LocalDate today);

    // Résiliation annoncée par une lettre envoyée : la date de fin est passée
    @Query("""
            SELECT c.id FROM ContractEntity c
            WHERE c.contractStatus IN (com.beyond.bycontract.contract.domain.model.ContractStatus.SIGNED, com.beyond.bycontract.contract.domain.model.ContractStatus.ACTIVE)
              AND c.terminationDate IS NOT NULL
              AND c.terminationDate < :today
            """)
    List<UUID> findIdsToTerminate(@Param("today") LocalDate today);

    @Query("SELECT c FROM ContractEntity c WHERE c.author.id = :idCreator")
    List<ContractEntity> findAllByIdCreator(@Param("idCreator") UUID idCreator);

    // Reconduction tacite à rattraper : actif, reconduit automatiquement, durée connue, date de fin dépassée, non-reconduction non notifiée
    @Query("""
            SELECT c.id FROM ContractEntity c
            WHERE c.contractStatus = :status
              AND c.autoRenew = true
              AND c.renewalPeriodMonths IS NOT NULL
              AND c.nonRenewalNotifiedAt IS NULL
              AND c.expirationDate < :today
            """)
    List<UUID> findIdsToRenew(@Param("status") ContractStatus status, @Param("today") LocalDate today);
}
