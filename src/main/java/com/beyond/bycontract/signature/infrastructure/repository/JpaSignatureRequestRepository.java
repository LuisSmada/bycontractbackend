package com.beyond.bycontract.signature.infrastructure.repository;

import com.beyond.bycontract.signature.domain.model.SignatureRequestStatus;
import com.beyond.bycontract.signature.infrastructure.entity.SignatureRequestEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

public interface JpaSignatureRequestRepository extends JpaRepository<SignatureRequestEntity, UUID> {

	Optional<SignatureRequestEntity> findFirstByIdContractAndStatus(UUID idContract, SignatureRequestStatus status);

	Optional<SignatureRequestEntity> findFirstByIdContractOrderByCreatedAtDesc(UUID idContract);

	boolean existsByIdContractAndStatus(UUID idContract, SignatureRequestStatus status);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT r FROM SignatureRequestEntity r WHERE r.externalId = :externalId")
	Optional<SignatureRequestEntity> findByExternalIdForUpdate(@Param("externalId") String externalId);

	void deleteByIdContract(UUID idContract);
}
