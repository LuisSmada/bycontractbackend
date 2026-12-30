package com.beyond.bycontract.signature.infrastructure.docuseal;

import com.beyond.bycontract.signature.application.port.SignatureGateway.SignerInput;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

/**
 * Convertit le contenu de l'éditeur (TipTap / ProseMirror JSON) en HTML pour DocuSeal, puis ajoute le bloc de signature.
 * Tout texte et tout attribut est échappé : le contenu vient de l'utilisateur et est rendu côté prestataire.
 */
@Component
public class ContractHtmlRenderer {

	private static final int MAX_DEPTH = 40;
	private static final int MAX_NODES = 100_000;
	private static final Set<String> TEXT_ALIGNS = Set.of("left", "right", "center", "justify");
	private static final Pattern SAFE_LINK = Pattern.compile("^(https?://|mailto:)[^\\s\"'<>]+$", Pattern.CASE_INSENSITIVE);
	private static final Pattern SAFE_COLOR = Pattern.compile("^#[0-9a-fA-F]{3,8}$");
	private static final int MAX_INDENT = 8;
	private static final int INDENT_STEP_PX = 32;
	private static final int MAX_IMAGE_WIDTH_PX = 2000;

	// Même mise en page que le PDF exporté par le front
	private static final String STYLE = """
			body { font-family: Georgia, Cambria, "Times New Roman", Times, serif; font-size: 14px; line-height: 1.625; color: #334155; margin: 0; }
			h1 { font-size: 28px; line-height: 1.2; color: #0f172a; margin: 24px 0 8px; }
			h2 { font-size: 19px; color: #0f172a; margin: 32px 0 16px; padding-bottom: 8px; border-bottom: 1px solid #e2e8f0; }
			h3 { font-size: 17.5px; color: #0f172a; margin: 0 0 10px; }
			p { margin: 0 0 16px; }
			a { color: #0f172a; font-weight: 500; }
			ul, ol { margin: 16px 0; padding-left: 23px; }
			li { margin: 7px 0; padding-left: 5px; }
			blockquote { margin: 22px 0; padding-left: 14px; border-left: 4px solid #e2e8f0; font-style: italic; font-weight: 500; color: #0f172a; }
			table { width: 100%; border-collapse: collapse; margin: 24px 0; font-size: 12px; line-height: 1.7; }
			th, td { border: 1px solid #cbd5e1; padding: 12px; vertical-align: top; }
			th { background: #f8fafc; font-weight: 600; text-align: left; }
			table[data-borders="false"] th, table[data-borders="false"] td { border-color: transparent; }
			img { display: block; max-width: 100%; height: auto; }
			p, h1, h2, h3, ul, ol, li, table, tr, blockquote, img { page-break-inside: avoid; }
			""";

	public String render(String contractName, JsonNode body, String plainText, List<SignerInput> signers, UnaryOperator<String> imageResolver) {
		StringBuilder content = new StringBuilder();

		boolean renderedFromJson = false;
		if (body != null && body.isObject() && body.hasNonNull("type")) {
			new Walker(content, imageResolver).render(body, 0);
			renderedFromJson = content.length() > 0;
		}
		if (!renderedFromJson) {
			appendPlainText(content, plainText);
		}

		return """
				<!DOCTYPE html>
				<html lang="fr">
				<head>
				<meta charset="UTF-8">
				<title>%s</title>
				<style>
				%s</style>
				</head>
				<body>
				%s
				%s
				</body>
				</html>
				""".formatted(escape(contractName), STYLE, content, signatureBlock(signers));
	}

	// Filigrane des comptes en essai, en bas à droite de chaque page. Le pied de page de DocuSeal ignore les marges de la page :
	// le retrait de 0,4 in (marge d'impression de la page) aligne le texte sur le bord droit du contenu.
	public String trialWatermark() {
		return "<p style=\"margin:0;padding:0 0.4in;text-align:right;font-family:Georgia,Cambria,'Times New Roman',Times,serif;font-size:8pt;color:#94a3b8\">"
				+ "Document édité grâce à BYCONTRACT</p>";
	}

	private void appendPlainText(StringBuilder out, String plainText) {
		if (plainText == null) {
			return;
		}
		for (String line : plainText.split("\\R")) {
			out.append("<p>").append(line.isBlank() ? "<br/>" : escape(line)).append("</p>\n");
		}
	}

	// Le bloc n'est jamais forcé sur une nouvelle page : il suit le texte, et les règles globales d'« évitement de coupure »
	// sont neutralisées ici (page-break-inside:auto) pour que le moteur de DocuSeal ne le repousse pas sur la page suivante
	private String signatureBlock(List<SignerInput> signers) {
		StringBuilder block = new StringBuilder("<div style=\"margin-top:36px;page-break-inside:auto\">\n<table style=\"width:100%;border-collapse:collapse;page-break-inside:auto\">\n");

		for (int i = 0; i < signers.size(); i += 2) {
			block.append("<tr>");
			for (SignerInput signer : signers.subList(i, Math.min(i + 2, signers.size()))) {
				String role = escape(signer.role());
				block.append("<td style=\"width:50%;border:none;padding:8px\">")
						.append("<p style=\"margin:0 0 2px\"><strong>").append(escape(signer.name())).append("</strong></p>")
						.append("<p style=\"margin:0 0 8px;font-size:9pt;color:#555\">").append(escape(signer.email())).append("</p>")
						.append("<p style=\"margin:0 0 2px;font-size:9pt\">Signature :</p>")
						.append("<signature-field name=\"Signature ").append(role).append("\" role=\"").append(role)
						.append("\" style=\"width:200px;height:60px;display:inline-block\"></signature-field>")
						.append("<p style=\"margin:6px 0 0;font-size:9pt\">Date : ")
						.append("<date-field name=\"Date ").append(role).append("\" role=\"").append(role)
						.append("\" format=\"DD/MM/YYYY\" style=\"width:100px;height:18px;display:inline-block\"></date-field></p>")
						.append("</td>");
			}
			block.append("</tr>\n");
		}

		return block.append("</table>\n</div>").toString();
	}

	private static String escape(String value) {
		return value == null ? "" : HtmlUtils.htmlEscape(value, "UTF-8");
	}

	private static final class Walker {
		private final StringBuilder out;
		private final UnaryOperator<String> imageResolver;
		private int nodeCount;

		Walker(StringBuilder out, UnaryOperator<String> imageResolver) {
			this.out = out;
			this.imageResolver = imageResolver;
		}

		void render(JsonNode node, int depth) {
			if (depth > MAX_DEPTH || ++nodeCount > MAX_NODES) {
				throw new IllegalArgumentException("Le contenu du contrat est trop complexe pour être converti en document.");
			}

			String type = node.path("type").asText("");
			JsonNode attrs = node.path("attrs");

			switch (type) {
				case "text" -> renderText(node);
				case "hardBreak" -> out.append("<br/>");
				case "horizontalRule" -> out.append("<hr/>\n");
				case "pageBreak" -> out.append("<div style=\"page-break-before:always\"></div>\n");
				case "image" -> renderImage(attrs);
				case "paragraph" -> block("p", blockStyle(attrs), node, depth);
				case "heading" -> block("h" + Math.min(6, Math.max(1, attrs.path("level").asInt(1))), blockStyle(attrs), node, depth);
				case "bulletList" -> block("ul", "", node, depth);
				case "orderedList" -> block("ol", attrs.path("start").isInt() ? " start=\"" + attrs.path("start").asInt() + "\"" : "", node, depth);
				case "listItem" -> block("li", "", node, depth);
				case "taskList" -> block("ul", " style=\"list-style:none;padding-left:0\"", node, depth);
				case "taskItem" -> {
					out.append("<li>").append(attrs.path("checked").asBoolean(false) ? "&#9745; " : "&#9744; ");
					children(node, depth);
					out.append("</li>\n");
				}
				// Les styles du tableau et de la citation sont dans la feuille de style : un style en ligne les écraserait
				case "blockquote" -> block("blockquote", "", node, depth);
				case "codeBlock" -> {
					out.append("<pre style=\"background:#f4f4f4;padding:8px;white-space:pre-wrap\"><code>");
					children(node, depth);
					out.append("</code></pre>\n");
				}
				case "table" -> block("table", attrs.path("borders").isBoolean() && !attrs.path("borders").asBoolean() ? " data-borders=\"false\"" : "", node, depth);
				case "tableRow" -> block("tr", "", node, depth);
				case "tableCell" -> block("td", spanAttributes(attrs), node, depth);
				case "tableHeader" -> block("th", spanAttributes(attrs), node, depth);
				// "doc" et tout nœud inconnu : on rend simplement les enfants
				default -> children(node, depth);
			}
		}

		private void block(String tag, String attributes, JsonNode node, int depth) {
			out.append('<').append(tag).append(attributes).append('>');
			if (node.path("content").isEmpty() && "p".equals(tag)) {
				out.append("<br/>");
			}
			children(node, depth);
			out.append("</").append(tag).append(">\n");
		}

		private void children(JsonNode node, int depth) {
			for (JsonNode child : node.path("content")) {
				render(child, depth + 1);
			}
		}

		private void renderText(JsonNode node) {
			List<String> closings = new ArrayList<>();

			for (JsonNode mark : node.path("marks")) {
				JsonNode attrs = mark.path("attrs");
				switch (mark.path("type").asText("")) {
					case "bold", "strong" -> open("<strong>", "</strong>", closings);
					case "italic", "em" -> open("<em>", "</em>", closings);
					case "underline" -> open("<u>", "</u>", closings);
					case "strike" -> open("<s>", "</s>", closings);
					case "code" -> open("<code>", "</code>", closings);
					case "subscript" -> open("<sub>", "</sub>", closings);
					case "superscript" -> open("<sup>", "</sup>", closings);
					case "highlight" -> open("<mark>", "</mark>", closings);
					case "link" -> {
						String href = attrs.path("href").asText("");
						if (SAFE_LINK.matcher(href).matches()) {
							open("<a href=\"" + escape(href) + "\">", "</a>", closings);
						}
					}
					case "textStyle" -> {
						String color = attrs.path("color").asText("");
						if (SAFE_COLOR.matcher(color).matches()) {
							open("<span style=\"color:" + color + "\">", "</span>", closings);
						}
					}
					default -> {
					}
				}
			}

			out.append(escape(node.path("text").asText("")));
			for (int i = closings.size() - 1; i >= 0; i--) {
				out.append(closings.get(i));
			}
		}

		private void open(String openTag, String closeTag, List<String> closings) {
			out.append(openTag);
			closings.add(closeTag);
		}

		private void renderImage(JsonNode attrs) {
			String safeSrc = imageResolver.apply(attrs.path("src").asText(""));
			if (safeSrc == null) {
				return;
			}
			out.append("<img src=\"").append(escape(safeSrc)).append("\" alt=\"").append(escape(attrs.path("alt").asText("")))
					.append('"').append(imageStyle(attrs)).append("/>");
		}

		// Largeur en pixels (bornée) et alignement ; une valeur qui n'est pas un nombre positif est ignorée
		private String imageStyle(JsonNode attrs) {
			StringBuilder style = new StringBuilder();
			JsonNode width = attrs.path("width");
			if (width.isNumber() && Double.isFinite(width.asDouble()) && width.asDouble() >= 1) {
				style.append("width:").append((int) Math.min(MAX_IMAGE_WIDTH_PX, Math.round(width.asDouble()))).append("px;");
			}
			switch (attrs.path("align").asText("")) {
				case "center" -> style.append("margin:0 auto;");
				case "right" -> style.append("margin-left:auto;");
				default -> {
				}
			}
			return style.length() == 0 ? "" : " style=\"" + style + "\"";
		}

		// text-align et retrait (indent de 1 à 8, 32 px par niveau) dans le même attribut style
		private String blockStyle(JsonNode attrs) {
			StringBuilder style = new StringBuilder();
			String align = attrs.path("textAlign").asText("");
			if (TEXT_ALIGNS.contains(align)) {
				style.append("text-align:").append(align).append(';');
			}
			JsonNode indent = attrs.path("indent");
			if (indent.isIntegralNumber() && indent.canConvertToInt() && indent.asInt() >= 1 && indent.asInt() <= MAX_INDENT) {
				style.append("margin-left:").append(indent.asInt() * INDENT_STEP_PX).append("px;");
			}
			if (style.length() == 0) {
				return "";
			}
			// Sans le point-virgule final, comme avant pour le seul text-align
			style.setLength(style.length() - 1);
			return " style=\"" + style + "\"";
		}

		private String spanAttributes(JsonNode attrs) {
			StringBuilder spans = new StringBuilder();
			int colspan = attrs.path("colspan").asInt(1);
			int rowspan = attrs.path("rowspan").asInt(1);
			if (colspan > 1 && colspan <= 50) {
				spans.append(" colspan=\"").append(colspan).append('"');
			}
			if (rowspan > 1 && rowspan <= 50) {
				spans.append(" rowspan=\"").append(rowspan).append('"');
			}
			return spans.toString();
		}
	}
}
