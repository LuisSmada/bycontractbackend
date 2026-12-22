package com.beyond.bycontract.amendment.application.service;

import com.beyond.bycontract.contract.domain.model.ContractCurrency;
import com.beyond.bycontract.contract.domain.model.ContractTerms;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Rédige le texte d'un avenant à partir des modifications demandées, et décrit les différences entre deux états d'un contrat. */
public final class AmendmentGenerator {

	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRANCE);

	private AmendmentGenerator() {
	}

	public record Change(String field, String label, Object before, Object after) {}

	public record Input(
			int number,
			String contractName,
			String contractTypeLabel,
			LocalDate contractEffectiveDate,
			// Devise du contrat : un avenant ne la change pas
			ContractCurrency currency,
			// État du contrat au moment de la rédaction
			ContractTerms before,
			ContractTerms changes,
			String senderName,
			String recipientName,
			String recipientContact,
			String summary,
			// Date d'effet de l'avenant ; null = à sa signature
			LocalDate effectiveDate,
			LocalDate documentDate
	) {}

	public record Result(String title, List<String> blocks, JsonNode body, String plainText) {}

	public static Result generate(Input in, ObjectMapper mapper) {
		List<String> blocks = new ArrayList<>();
		String title = "Avenant n°" + in.number() + " — " + in.contractName();

		blocks.add("AVENANT N°" + in.number() + "\nau contrat « " + in.contractName() + " »");

		String recipient = in.recipientName();
		if (in.recipientContact() != null && !in.recipientContact().isBlank()) {
			recipient += ", représenté(e) par " + in.recipientContact();
		}
		blocks.add("Entre les soussignés :\n" + in.senderName() + ", d'une part,\net\n" + recipient + ", d'autre part.");

		blocks.add("Les parties ont conclu le contrat « " + in.contractName() + " » (" + in.contractTypeLabel() + ")"
				+ (in.contractEffectiveDate() == null ? "" : ", pris d'effet le " + DATE.format(in.contractEffectiveDate()))
				+ ". Elles sont convenues de ce qui suit.");

		StringBuilder object = new StringBuilder("Article 1 — Objet\nLe présent avenant n°" + in.number() + " a pour objet de modifier le contrat susvisé.");
		if (in.summary() != null && !in.summary().isBlank()) {
			object.append("\nObjet : ").append(in.summary().trim());
		}
		blocks.add(object.toString());

		int article = 2;
		List<Change> changes = describe(in.before(), merge(in.before(), in.changes()));
		if (!changes.isEmpty()) {
			StringBuilder modifications = new StringBuilder("Article " + article++ + " — Modifications");
			for (Change change : changes) {
				modifications.append("\n- ").append(sentence(change, in.currency()));
			}
			blocks.add(modifications.toString());
		}

		blocks.add("Article " + article++ + " — Date d'effet\nLe présent avenant prend effet "
				+ (in.effectiveDate() == null ? "à la date de sa dernière signature." : "le " + DATE.format(in.effectiveDate()) + "."));
		blocks.add("Article " + article + " — Autres dispositions\nToutes les autres clauses du contrat demeurent inchangées et continuent de produire leurs effets.");
		blocks.add("Fait en deux exemplaires originaux, le " + DATE.format(in.documentDate()) + ".");

		return new Result(title, blocks, toTipTap(blocks, mapper), String.join("\n\n", blocks));
	}

	/** Différences entre deux états : seuls les champs qui changent réellement sont retournés. */
	public static List<Change> describe(ContractTerms before, ContractTerms after) {
		List<Change> changes = new ArrayList<>();
		if (!Objects.equals(before.expirationDate(), after.expirationDate())) {
			changes.add(new Change("expirationDate", "Date de fin ou de prochaine reconduction", before.expirationDate(), after.expirationDate()));
		}
		if (!sameAmount(before.value(), after.value())) {
			changes.add(new Change("value", "Valeur du contrat", before.value(), after.value()));
		}
		if (!Objects.equals(before.noticePeriodDays(), after.noticePeriodDays())) {
			changes.add(new Change("noticePeriodDays", "Préavis (jours)", before.noticePeriodDays(), after.noticePeriodDays()));
		}
		if (!Objects.equals(before.autoRenew(), after.autoRenew())) {
			changes.add(new Change("autoRenew", "Reconduction tacite", before.autoRenew(), after.autoRenew()));
		}
		if (!Objects.equals(before.renewalPeriodMonths(), after.renewalPeriodMonths())) {
			changes.add(new Change("renewalPeriodMonths", "Durée de reconduction (mois)", before.renewalPeriodMonths(), after.renewalPeriodMonths()));
		}
		return changes;
	}

	// Remplace les champs renseignés dans la demande (null = inchangé)
	static ContractTerms merge(ContractTerms before, ContractTerms changes) {
		return new ContractTerms(
				changes.expirationDate() != null ? changes.expirationDate() : before.expirationDate(),
				changes.value() != null ? changes.value() : before.value(),
				changes.noticePeriodDays() != null ? changes.noticePeriodDays() : before.noticePeriodDays(),
				changes.autoRenew() != null ? changes.autoRenew() : before.autoRenew(),
				changes.renewalPeriodMonths() != null ? changes.renewalPeriodMonths() : before.renewalPeriodMonths()
		);
	}

	private static String sentence(Change change, ContractCurrency currency) {
		return switch (change.field()) {
			case "expirationDate" -> "La date de fin (ou de prochaine reconduction) du contrat est fixée au " + DATE.format((LocalDate) change.after())
					+ (change.before() == null ? "." : " (précédemment : " + DATE.format((LocalDate) change.before()) + ").");
			case "value" -> "La valeur du contrat est fixée à " + currency.format((BigDecimal) change.after())
					+ (change.before() == null ? "." : " (précédemment : " + currency.format((BigDecimal) change.before()) + ").");
			case "noticePeriodDays" -> "Le préavis est fixé à " + change.after() + " jours"
					+ (change.before() == null ? "." : " (précédemment : " + change.before() + " jours).");
			case "autoRenew" -> Boolean.TRUE.equals(change.after())
					? "Le contrat est reconduit tacitement à son échéance."
					: "Le contrat n'est plus reconduit tacitement : il prendra fin à son échéance.";
			case "renewalPeriodMonths" -> "La durée de chaque reconduction est fixée à " + change.after() + " mois.";
			default -> throw new IllegalStateException("Champ inconnu : " + change.field());
		};
	}

	private static boolean sameAmount(BigDecimal a, BigDecimal b) {
		return a == null ? b == null : b != null && a.compareTo(b) == 0;
	}

	// Un paragraphe TipTap par bloc ; les retours à la ligne d'un bloc deviennent des hardBreak
	private static JsonNode toTipTap(List<String> blocks, ObjectMapper mapper) {
		ObjectNode doc = mapper.createObjectNode().put("type", "doc");
		ArrayNode content = doc.putArray("content");
		for (String block : blocks) {
			ArrayNode inline = content.addObject().put("type", "paragraph").putArray("content");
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
