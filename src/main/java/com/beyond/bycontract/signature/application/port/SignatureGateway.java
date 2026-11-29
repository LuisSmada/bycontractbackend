package com.beyond.bycontract.signature.application.port;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Port vers le prestataire de signature électronique (DocuSeal aujourd'hui, Yousign/Universign plus tard).
 */
public interface SignatureGateway {

	record SignerInput(String name, String email, String role) {}

	record CreateSubmissionCommand(
			String name,
			String html,
			String htmlFooter,
			List<SignerInput> signers,
			String replyTo,
			String bccCompleted,
			String messageSubject,
			String messageBody,
			Instant expireAt,
			Map<String, String> metadata
	) {}

	record CreatedSigner(String role, String email, String submitterId) {}

	record CreatedSubmission(String externalId, List<CreatedSigner> signers) {}

	record SubmissionState(String status, String signedDocumentUrl, String auditLogUrl) {}

	CreatedSubmission createSubmission(CreateSubmissionCommand command);

	SubmissionState getSubmission(String externalId);

	byte[] download(String url);

	// Archive la demande : les liens de signature deviennent inutilisables
	void cancelSubmission(String externalId);
}
