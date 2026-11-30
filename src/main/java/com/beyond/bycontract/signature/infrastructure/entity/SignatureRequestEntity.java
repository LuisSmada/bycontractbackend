package com.beyond.bycontract.signature.infrastructure.entity;

import com.beyond.bycontract.signature.domain.model.SignatureRequestStatus;
import com.beyond.bycontract.signature.domain.model.Signer;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "signature_requests", indexes = {
		@Index(name = "idx_signature_requests_contract", columnList = "id_contract"),
		@Index(name = "idx_signature_requests_letter", columnList = "id_letter"),
		@Index(name = "idx_signature_requests_amendment", columnList = "id_amendment"),
		@Index(name = "idx_signature_requests_external", columnList = "external_id", unique = true)
})
@Getter
@Setter
public class SignatureRequestEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	private UUID id;

	@Column(name = "id_contract", nullable = false)
	private UUID idContract;

	@Column(name = "external_id", nullable = false)
	private String externalId;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false)
	private SignatureRequestStatus status;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "signers", nullable = false)
	private List<Signer> signers;

	@Column(name = "document_hash")
	private String documentHash;

	@Column(name = "signed_document_key")
	private String signedDocumentKey;

	@Column(name = "audit_log_key")
	private String auditLogKey;

	@Column(name = "signed_document_hash")
	private String signedDocumentHash;

	@Column(name = "decline_reason", length = 1000)
	private String declineReason;

	@Column(name = "expires_at")
	private LocalDateTime expiresAt;

	@CreationTimestamp
	@Column(name = "created_at", updatable = false)
	private LocalDateTime createdAt;

	@Column(name = "completed_at")
	private LocalDateTime completedAt;

	// Null pour une demande de signature de contrat ; sinon la lettre concernée
	@Column(name = "id_letter")
	private UUID idLetter;

	// Null sauf pour une demande de signature d'avenant
	@Column(name = "id_amendment")
	private UUID idAmendment;

	@Version
	@Column(name = "version", nullable = false)
	private Integer version;
}
