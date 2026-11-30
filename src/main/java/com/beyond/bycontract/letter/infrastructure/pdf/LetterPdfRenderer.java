package com.beyond.bycontract.letter.infrastructure.pdf;

import com.fasterxml.jackson.databind.JsonNode;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Génère le PDF d'une lettre (A4, police Helvetica) à partir du texte du document TipTap.
 * La mise en forme riche (gras, listes) n'est pas reprise : une lettre est du texte courant. Le PDF signé produit par DocuSeal
 * est, lui, rendu depuis le document complet.
 */
@Component
public class LetterPdfRenderer {

	private static final float MARGIN = 62;
	private static final float FONT_SIZE = 11;
	private static final float LEADING = 15;
	private static final float PARAGRAPH_GAP = 9;

	public byte[] render(String title, JsonNode body, String fallbackPlainText) {
		List<String> blocks = extractBlocks(body, fallbackPlainText);

		try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			PDDocumentInformation info = new PDDocumentInformation();
			info.setTitle(title);
			info.setCreator("BYCONTRACT");
			document.setDocumentInformation(info);

			PDType1Font font = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
			float maxWidth = PDRectangle.A4.getWidth() - 2 * MARGIN;

			PDPage page = new PDPage(PDRectangle.A4);
			document.addPage(page);
			PDPageContentStream stream = new PDPageContentStream(document, page);
			float y = PDRectangle.A4.getHeight() - MARGIN;

			for (String block : blocks) {
				for (String rawLine : block.split("\n", -1)) {
					for (String line : wrap(sanitize(rawLine, font), font, maxWidth)) {
						if (y < MARGIN) {
							stream.close();
							page = new PDPage(PDRectangle.A4);
							document.addPage(page);
							stream = new PDPageContentStream(document, page);
							y = PDRectangle.A4.getHeight() - MARGIN;
						}
						stream.beginText();
						stream.setFont(font, FONT_SIZE);
						stream.newLineAtOffset(MARGIN, y);
						stream.showText(line);
						stream.endText();
						y -= LEADING;
					}
				}
				y -= PARAGRAPH_GAP;
			}
			stream.close();

			document.save(out);
			return out.toByteArray();
		} catch (IOException e) {
			throw new IllegalStateException("Génération du PDF impossible", e);
		}
	}

	// Un bloc par nœud de premier niveau ; à défaut de document TipTap, le texte brut découpé en paragraphes
	static List<String> extractBlocks(JsonNode body, String fallbackPlainText) {
		List<String> blocks = new ArrayList<>();
		if (body != null && body.path("content").isArray() && !body.path("content").isEmpty()) {
			for (JsonNode node : body.path("content")) {
				StringBuilder text = new StringBuilder();
				collectText(node, text);
				blocks.add(text.toString());
			}
		} else if (fallbackPlainText != null) {
			blocks.addAll(List.of(fallbackPlainText.split("\n\n")));
		}
		return blocks;
	}

	private static void collectText(JsonNode node, StringBuilder out) {
		switch (node.path("type").asText()) {
			case "text" -> out.append(node.path("text").asText());
			case "hardBreak" -> out.append('\n');
			case "listItem" -> {
				out.append("• ");
				node.path("content").forEach(child -> collectText(child, out));
				out.append('\n');
			}
			default -> node.path("content").forEach(child -> {
				collectText(child, out);
				if (child.path("type").asText().equals("paragraph") || child.path("type").asText().equals("heading")) {
					out.append('\n');
				}
			});
		}
	}

	// Les polices standard n'acceptent que l'encodage WinAnsi : les caractères hors de cet ensemble sont remplacés
	static String sanitize(String text, PDType1Font font) {
		StringBuilder clean = new StringBuilder();
		for (char c : text.replace('\u202f', ' ').replace('\u00a0', ' ').replace("\t", "    ").toCharArray()) {
			if (c < 32) {
				continue;
			}
			try {
				font.encode(String.valueOf(c));
				clean.append(c);
			} catch (IllegalArgumentException | IOException e) {
				clean.append('?');
			}
		}
		return clean.toString();
	}

	private static List<String> wrap(String text, PDType1Font font, float maxWidth) throws IOException {
		List<String> lines = new ArrayList<>();
		if (text.isBlank()) {
			lines.add("");
			return lines;
		}
		StringBuilder current = new StringBuilder();
		for (String word : text.split(" ")) {
			String candidate = current.isEmpty() ? word : current + " " + word;
			if (width(candidate, font) <= maxWidth) {
				current = new StringBuilder(candidate);
				continue;
			}
			if (!current.isEmpty()) {
				lines.add(current.toString());
			}
			// Un mot plus long qu'une ligne (adresse, URL) est coupé au caractère
			String remaining = word;
			while (width(remaining, font) > maxWidth) {
				int cut = remaining.length();
				while (cut > 1 && width(remaining.substring(0, cut), font) > maxWidth) {
					cut--;
				}
				lines.add(remaining.substring(0, cut));
				remaining = remaining.substring(cut);
			}
			current = new StringBuilder(remaining);
		}
		if (!current.isEmpty()) {
			lines.add(current.toString());
		}
		return lines;
	}

	private static float width(String text, PDType1Font font) throws IOException {
		return font.getStringWidth(text) / 1000 * FONT_SIZE;
	}
}
