package com.beyond.bycontract.signature.infrastructure.repository;

import com.beyond.bycontract.signature.domain.model.SignatureRequestStatus;
import com.beyond.bycontract.signature.infrastructure.entity.SignatureRequestEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface JpaSignatureRequestRepository extends JpaRepository<SignatureRequestEntity, UUID> {

	// Les demandes de lettres et d'avenants sont exclues : un contrat n'est concerné que par ses propres demandes de signature
	Optional<SignatureRequestEntity> findFirstByIdContractAndStatusAndIdLetterIsNullAndIdAmendmentIsNull(UUID idContract, SignatureRequestStatus status);

	Optional<SignatureRequestEntity> findFirstByIdContractAndIdLetterIsNullAndIdAmendmentIsNullOrderByCreatedAtDesc(UUID idContract);

	boolean existsByIdContractAndStatusAndIdLetterIsNullAndIdAmendmentIsNull(UUID idContract, SignatureRequestStatus status);

	// Dernière demande de chaque contrat (hors lettres et avenants)
	@Query("""
			SELECT r.idContract, r.status FROM SignatureRequestEntity r
			WHERE r.idContract IN :idContracts AND r.idLetter IS NULL AND r.idAmendment IS NULL
			AND r.createdAt = (SELECT MAX(r2.createdAt) FROM SignatureRequestEntity r2
				WHERE r2.idContract = r.idContract AND r2.idLetter IS NULL AND r2.idAmendment IS NULL)
			""")
	List<Object[]> findLatestStatusByContractIds(@Param("idContracts") Collection<UUID> idContracts);

	Optional<SignatureRequestEntity> findFirstByIdAmendmentAndStatus(UUID idAmendment, SignatureRequestStatus status);

	Optional<SignatureRequestEntity> findFirstByIdAmendmentOrderByCreatedAtDesc(UUID idAmendment);

	boolean existsByIdAmendmentAndStatus(UUID idAmendment, SignatureRequestStatus status);

	void deleteByIdAmendment(UUID idAmendment);

	Optional<SignatureRequestEntity> findFirstByIdLetterAndStatus(UUID idLetter, SignatureRequestStatus status);

	Optional<SignatureRequestEntity> findFirstByIdLetterOrderByCreatedAtDesc(UUID idLetter);

	boolean existsByIdLetterAndStatus(UUID idLetter, SignatureRequestStatus status);

	void deleteByIdLetter(UUID idLetter);

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT r FROM SignatureRequestEntity r WHERE r.externalId = :externalId")
	Optional<SignatureRequestEntity> findByExternalIdForUpdate(@Param("externalId") String externalId);

	void deleteByIdContract(UUID idContract);
}
