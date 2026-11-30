package com.beyond.bycontract.signature.infrastructure.repository;

import com.beyond.bycontract.shared.exception.ResourceNotFoundException;
import com.beyond.bycontract.signature.domain.model.SignatureRequest;
import com.beyond.bycontract.signature.domain.model.SignatureRequestStatus;
import com.beyond.bycontract.signature.domain.repository.SignatureRequestRepository;
import com.beyond.bycontract.signature.infrastructure.entity.SignatureRequestEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@RequiredArgsConstructor
public class SignatureRequestRepositoryAdapter implements SignatureRequestRepository {

	private final JpaSignatureRequestRepository jpaRepository;

	@Override
	public SignatureRequest save(SignatureRequest request) {
		SignatureRequestEntity entity = request.getId() == null
				? new SignatureRequestEntity()
				: jpaRepository.findById(request.getId())
				.orElseThrow(() -> new ResourceNotFoundException("Demande de signature introuvable : " + request.getId()));

		entity.setIdContract(request.getIdContract());
		entity.setExternalId(request.getExternalId());
		entity.setStatus(request.getStatus());
		entity.setSigners(List.copyOf(request.getSigners()));
		entity.setDocumentHash(request.getDocumentHash());
		entity.setSignedDocumentKey(request.getSignedDocumentKey());
		entity.setAuditLogKey(request.getAuditLogKey());
		entity.setSignedDocumentHash(request.getSignedDocumentHash());
		entity.setDeclineReason(request.getDeclineReason());
		entity.setExpiresAt(request.getExpiresAt());
		entity.setCompletedAt(request.getCompletedAt());
		entity.setIdLetter(request.getIdLetter());

		return toDomain(jpaRepository.save(entity));
	}

	@Override
	public Optional<SignatureRequest> findPendingByContractId(UUID idContract) {
		return jpaRepository.findFirstByIdContractAndStatusAndIdLetterIsNull(idContract, SignatureRequestStatus.PENDING).map(this::toDomain);
	}

	@Override
	public Optional<SignatureRequest> findLatestByContractId(UUID idContract) {
		return jpaRepository.findFirstByIdContractAndIdLetterIsNullOrderByCreatedAtDesc(idContract).map(this::toDomain);
	}

	@Override
	public Optional<SignatureRequest> findByExternalIdForUpdate(String externalId) {
		return jpaRepository.findByExternalIdForUpdate(externalId).map(this::toDomain);
	}

	@Override
	public boolean existsPendingByContractId(UUID idContract) {
		return jpaRepository.existsByIdContractAndStatusAndIdLetterIsNull(idContract, SignatureRequestStatus.PENDING);
	}

	@Override
	public Optional<SignatureRequest> findPendingByLetterId(UUID idLetter) {
		return jpaRepository.findFirstByIdLetterAndStatus(idLetter, SignatureRequestStatus.PENDING).map(this::toDomain);
	}

	@Override
	public Optional<SignatureRequest> findLatestByLetterId(UUID idLetter) {
		return jpaRepository.findFirstByIdLetterOrderByCreatedAtDesc(idLetter).map(this::toDomain);
	}

	@Override
	public boolean existsPendingByLetterId(UUID idLetter) {
		return jpaRepository.existsByIdLetterAndStatus(idLetter, SignatureRequestStatus.PENDING);
	}

	@Override
	public void deleteByLetterId(UUID idLetter) {
		jpaRepository.deleteByIdLetter(idLetter);
	}

	@Override
	public void deleteByContractId(UUID idContract) {
		jpaRepository.deleteByIdContract(idContract);
	}

	private SignatureRequest toDomain(SignatureRequestEntity entity) {
		return new SignatureRequest(
				entity.getId(),
				entity.getIdContract(),
				entity.getExternalId(),
				entity.getStatus(),
				List.copyOf(entity.getSigners()),
				entity.getDocumentHash(),
				entity.getSignedDocumentKey(),
				entity.getAuditLogKey(),
				entity.getSignedDocumentHash(),
				entity.getDeclineReason(),
				entity.getExpiresAt(),
				entity.getCreatedAt(),
				entity.getCompletedAt(),
				entity.getIdLetter()
		);
	}
}
