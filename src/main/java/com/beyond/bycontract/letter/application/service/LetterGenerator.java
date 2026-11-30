package com.beyond.bycontract.letter.application.service;

import com.beyond.bycontract.letter.domain.model.LetterKind;
import com.beyond.bycontract.letter.domain.model.SendingMethod;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Rédige le texte d'une lettre de non-reconduction ou de résiliation à partir des données du contrat.
 * Les informations manquantes (adresses) sont remplacées par un champ entre crochets que l'utilisateur complète avant l'envoi.
 */
public final class LetterGenerator {

	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRANCE);

	public static final String SENDER_ADDRESS_PLACEHOLDER = "[Adresse de l'expéditeur]";
	public static final String RECIPIENT_ADDRESS_PLACEHOLDER = "[Adresse du destinataire]";

	private LetterGenerator() {
	}

	public record Input(
			LetterKind kind,
			String contractName,
			String contractTypeLabel,
			LocalDate effectiveDate,
			LocalDate expirationDate,
			Integer noticePeriodDays,
			Integer renewalPeriodMonths,
			String senderName,
			String senderAddress,
			String recipientName,
			// Personne à l'attention de laquelle la lettre est adressée (contact principal d'une entreprise), facultatif
			String recipientContact,
			String recipientAddress,
			// Ville du « Fait à », facultatif
			String place,
			LocalDate letterDate,
			// Date de fin du contrat
			LocalDate endDate,
			SendingMethod sendingMethod,
			// Motif de la résiliation, facultatif
			String reason
	) {}

	public record Result(String title, List<String> blocks, com.fasterxml.jackson.databind.JsonNode body, String plainText) {}

	public static Result generate(Input in, ObjectMapper mapper) {
		List<String> blocks = new ArrayList<>();

		blocks.add(in.senderName() + "\n" + orPlaceholder(in.senderAddress(), SENDER_ADDRESS_PLACEHOLDER));

		String recipient = in.recipientName();
		if (in.recipientContact() != null && !in.recipientContact().isBlank()) {
			recipient += "\nÀ l'attention de " + in.recipientContact();
		}
		blocks.add(recipient + "\n" + orPlaceholder(in.recipientAddress(), RECIPIENT_ADDRESS_PLACEHOLDER));

		blocks.add((in.place() == null || in.place().isBlank() ? "Le " : "Fait à " + in.place().trim() + ", le ") + DATE.format(in.letterDate()));

		boolean nonRenewal = in.kind() == LetterKind.NON_RENEWAL;
		String subject = nonRenewal ? "Notification de non-reconduction" : "Résiliation";
		SendingMethod method = in.sendingMethod() == null ? SendingMethod.REGISTERED_LETTER : in.sendingMethod();
		blocks.add("Objet : " + subject + " du contrat « " + in.contractName() + " »\n" + method.getLabel());

		blocks.add("Madame, Monsieur,");

		if (nonRenewal) {
			blocks.add(nonRenewalIntro(in));
			blocks.add(noticeParagraph(in, true));
		} else {
			blocks.add("Par la présente, je vous notifie la résiliation du contrat « " + in.contractName() + " » (" + in.contractTypeLabel() + ")"
					+ (in.effectiveDate() == null ? "" : ", conclu avec effet au " + DATE.format(in.effectiveDate())) + ".");
			if (in.reason() != null && !in.reason().isBlank()) {
				blocks.add("Motif : " + in.reason().trim());
			}
			blocks.add(noticeParagraph(in, false));
		}

		blocks.add("Je vous remercie de bien vouloir me confirmer par écrit la prise en compte de cette décision et la date de fin du contrat.");
		blocks.add("Veuillez agréer, Madame, Monsieur, l'expression de mes salutations distinguées.");
		blocks.add(in.senderName());

		String title = (nonRenewal ? "Non-reconduction — " : "Résiliation — ") + in.contractName();
		return new Result(title, blocks, toTipTap(blocks, mapper), String.join("\n\n", blocks));
	}

	private static String nonRenewalIntro(Input in) {
		StringBuilder text = new StringBuilder("Le contrat « ").append(in.contractName()).append(" » (").append(in.contractTypeLabel()).append(")");
		if (in.effectiveDate() != null) {
			text.append(", pris d'effet le ").append(DATE.format(in.effectiveDate())).append(",");
		}
		text.append(" arrive à échéance le ").append(DATE.format(in.expirationDate())).append(" et se reconduit tacitement");
		if (in.renewalPeriodMonths() != null) {
			text.append(" pour une période de ").append(in.renewalPeriodMonths()).append(" mois");
		}
		text.append(". Je vous notifie par la présente ma décision de ne pas le reconduire.");
		return text.toString();
	}

	private static String noticeParagraph(Input in, boolean nonRenewal) {
		boolean hasNotice = in.noticePeriodDays() != null && in.noticePeriodDays() > 0;
		String notice = hasNotice
				? "Cette notification est adressée dans le respect du préavis de " + in.noticePeriodDays() + " jours prévu au contrat. "
				: "";
		if (nonRenewal) {
			return notice + "En conséquence, le contrat prendra fin le " + DATE.format(in.endDate()) + " et ne sera pas renouvelé.";
		}
		return notice + "Cette résiliation prend effet le " + DATE.format(in.endDate()) + ".";
	}

	private static String orPlaceholder(String value, String placeholder) {
		return value == null || value.isBlank() ? placeholder : value.trim();
	}

	// Un paragraphe TipTap par bloc ; les retours à la ligne d'un bloc deviennent des hardBreak
	private static com.fasterxml.jackson.databind.JsonNode toTipTap(List<String> blocks, ObjectMapper mapper) {
		ObjectNode doc = mapper.createObjectNode().put("type", "doc");
		ArrayNode content = doc.putArray("content");
		for (String block : blocks) {
			ObjectNode paragraph = content.addObject().put("type", "paragraph");
			ArrayNode inline = paragraph.putArray("content");
			String[] lines = block.split("\n");
			for (int i = 0; i < lines.length; i++) {
				if (i > 0) {
					inline.addObject().put("type", "hardBreak");
				}
				if (!lines[i].isEmpty()) {
					inline.addObject().put("type", "text").put("text", lines[i]);
				}
			}
		}
		return doc;
	}
}
