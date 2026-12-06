package com.beyond.bycontract.letter.infrastructure.entity;

import com.beyond.bycontract.letter.domain.model.LetterKind;
import com.beyond.bycontract.letter.domain.model.LetterStatus;
import com.beyond.bycontract.letter.domain.model.SendingMethod;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "letters", indexes = {
		@Index(name = "idx_letters_contract", columnList = "contract_id"),
		@Index(name = "idx_letters_owner", columnList = "owner_id"),
		@Index(name = "idx_letters_deadline", columnList = "deadline_id")
})
@Getter
@Setter
public class LetterEntity {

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

	@Enumerated(EnumType.STRING)
	@Column(name = "kind", nullable = false, length = 20)
	private LetterKind kind;

	@Column(name = "title", nullable = false, length = 300)
	private String title;

	@JdbcTypeCode(SqlTypes.JSON)
	@Column(name = "body")
	private JsonNode body;

	@Column(name = "plain_text", columnDefinition = "text")
	private String plainText;

	@Column(name = "letter_date", nullable = false)
	private LocalDate letterDate;

	@Column(name = "notice_deadline")
	private LocalDate noticeDeadline;

	@Column(name = "end_date")
	private LocalDate endDate;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 30)
	private LetterStatus status;

	@Column(name = "signed_pdf_key")
	private String signedPdfKey;

	@Column(name = "sent_at")
	private LocalDate sentAt;

	@Enumerated(EnumType.STRING)
	@Column(name = "sent_method", length = 30)
	private SendingMethod sentMethod;

	@Column(name = "created_at", nullable = false)
	private LocalDateTime createdAt;

	@Column(name = "modified_at", nullable = false)
	private LocalDateTime modifiedAt;
}
