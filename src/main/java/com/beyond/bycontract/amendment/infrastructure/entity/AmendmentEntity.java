package com.beyond.bycontract.amendment.infrastructure.entity;

import com.beyond.bycontract.amendment.domain.model.AmendmentStatus;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "amendments", indexes = {
		@Index(name = "idx_amendments_contract", columnList = "contract_id"),
		@Index(name = "idx_amendments_owner", columnList = "owner_id"),
		@Index(name = "idx_amendments_deadline", columnList = "deadline_id")
}, uniqueConstraints = {
		@UniqueConstraint(name = "uq_amendments_contract_number", columnNames = {"contract_id", "number"})
})
@Getter
@Setter
public class AmendmentEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.UUID)
	@Column(name = "id")
	private UUID id;

	@Column(name = "contract_id", nullable = false)
	private UUID contractId;

	@Column(name = "deadline_id")
	private UUID deadlineId;

	@Column(name = "owner_id", nullable = false)
	private UUID ownerId;

	@Column(name = "number", nullable = false)
	private int number;

	@Column(name = "title", nullable = false, length = 300)
	private String title;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 30)
	private AmendmentStatus status;

	@Column(name = "summary", length = 1000)
	private String summary;

	@Column(name = "effective_date")
	private LocalDate effectiveDate;

	@Column(name = "new_expiration_date")
	private LocalDate newExpirationDate;

	@Column(name = "new_value", precision = 19, scale = 2)
	private BigDecimal newValue;

	@Column(name = "new_notice_period_days")
	private Integer newNoticePeriodDays;

	@Column(name = "new_auto_renew")
	private Boolean newAutoRenew;

	@Column(name = "new_renewal_period_months")
	private Integer newRenewalPeriodMonths;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "body")
	private JsonNode body;

	@Column(name = "plain_text", columnDefinition = "text")
	private String plainText;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "applied_changes")
	private JsonNode appliedChanges;

	@Column(name = "signed_at")
	private LocalDate signedAt;

	@Column(name = "signed_pdf_key")
	private String signedPdfKey;

	@Column(name = "applied_at")
	private LocalDateTime appliedAt;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	@Column(name = "modified_at", nullable = false)
	private LocalDateTime modifiedAt;
}
