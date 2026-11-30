package com.beyond.bycontract.deadline.application.service;

import com.beyond.bycontract.deadline.application.dto.DeadlineResponse;
import com.beyond.bycontract.deadline.domain.model.DeadlineType;
import com.beyond.bycontract.shared.utils.EuroFormat;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Génère un calendrier iCalendar (RFC 5545) : une journée entière par échéance, avec un rappel la veille à 09:00
 * et, si l'échéance a une date de rappel, une seconde alarme ce jour-là à 09:00 (heure de Paris).
 */
public final class IcsWriter {

	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
	private static final DateTimeFormatter DATE_TIME_UTC = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'").withZone(ZoneOffset.UTC);
	private static final ZoneId PARIS = ZoneId.of("Europe/Paris");
	private static final int MAX_LINE_OCTETS = 75;

	private IcsWriter() {
	}

	public static String write(List<DeadlineResponse> deadlines, Instant now) {
		List<String> lines = new ArrayList<>();
		lines.add("BEGIN:VCALENDAR");
		lines.add("VERSION:2.0");
		lines.add("PRODID:-//BYCONTRACT//Echeances//FR");
		lines.add("CALSCALE:GREGORIAN");
		lines.add("METHOD:PUBLISH");
		lines.add("X-WR-CALNAME:BYCONTRACT - Échéances");
		// Les applications de calendrier abonnées interrogent le flux à cet intervalle
		lines.add("REFRESH-INTERVAL;VALUE=DURATION:PT6H");
		lines.add("X-PUBLISHED-TTL:PT6H");

		for (DeadlineResponse deadline : deadlines) {
			addEvent(lines, deadline, now);
		}

		lines.add("END:VCALENDAR");

		StringBuilder out = new StringBuilder();
		for (String line : lines) {
			out.append(fold(line)).append("\r\n");
		}
		return out.toString();
	}

	private static void addEvent(List<String> lines, DeadlineResponse deadline, Instant now) {
		String summary = deadline.amountAtStake() == null ? deadline.title() : deadline.title() + " — " + EuroFormat.format(deadline.amountAtStake());

		lines.add("BEGIN:VEVENT");
		lines.add("UID:deadline-" + deadline.id() + "@bycontract");
		lines.add("DTSTAMP:" + DATE_TIME_UTC.format(now));
		lines.add("DTSTART;VALUE=DATE:" + DATE.format(deadline.dueDate()));
		lines.add("DTEND;VALUE=DATE:" + DATE.format(deadline.dueDate().plusDays(1)));
		lines.add("SUMMARY:" + escape(summary));
		lines.add("DESCRIPTION:" + escape(description(deadline)));
		lines.add("CATEGORIES:" + escape(label(deadline.type())));
		lines.add("TRANSP:TRANSPARENT");
		lines.add("STATUS:CONFIRMED");

		// Veille à 09:00 : l'événement dure toute la journée et commence à minuit
		addAlarm(lines, "TRIGGER:-PT15H", "Échéance demain : " + deadline.title());

		LocalDate reminder = deadline.reminderDate();
		if (reminder != null) {
			Instant reminderAt = reminder.atTime(LocalTime.of(9, 0)).atZone(PARIS).toInstant();
			addAlarm(lines, "TRIGGER;VALUE=DATE-TIME:" + DATE_TIME_UTC.format(reminderAt), "Rappel : " + deadline.title());
		}
		lines.add("END:VEVENT");
	}

	private static void addAlarm(List<String> lines, String trigger, String text) {
		lines.add("BEGIN:VALARM");
		lines.add("ACTION:DISPLAY");
		lines.add("DESCRIPTION:" + escape(text));
		lines.add(trigger);
		lines.add("END:VALARM");
	}

	private static String description(DeadlineResponse deadline) {
		List<String> parts = new ArrayList<>();
		if (deadline.contractName() != null) {
			parts.add("Contrat : " + deadline.contractName());
		}
		if (deadline.party() != null) {
			parts.add("Partie : " + deadline.party().name());
		}
		if (deadline.amountAtStake() != null) {
			parts.add("Argent en jeu : " + EuroFormat.format(deadline.amountAtStake()));
		}
		parts.add("Type : " + label(deadline.type()));
		return String.join("\n", parts);
	}

	static String label(DeadlineType type) {
		return switch (type) {
			case EXPIRATION -> "Expiration";
			case RENEWAL -> "Reconduction tacite";
			case NOTICE_PERIOD -> "Fin du préavis";
			case CUSTOM -> "Échéance personnalisée";
		};
	}

	// RFC 5545 §3.3.11 : \ ; , et les retours à la ligne
	static String escape(String text) {
		return text.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,").replace("\r", "").replace("\n", "\\n");
	}

	// RFC 5545 §3.1 : lignes de 75 octets au plus, les suites commencent par une espace ; on ne coupe jamais un caractère UTF-8
	static String fold(String line) {
		if (line.getBytes(StandardCharsets.UTF_8).length <= MAX_LINE_OCTETS) {
			return line;
		}
		StringBuilder out = new StringBuilder();
		StringBuilder current = new StringBuilder();
		int octets = 0;
		int limit = MAX_LINE_OCTETS;
		for (int i = 0; i < line.length(); ) {
			int codePoint = line.codePointAt(i);
			String character = new String(Character.toChars(codePoint));
			int size = character.getBytes(StandardCharsets.UTF_8).length;
			if (octets + size > limit) {
				out.append(current).append("\r\n ");
				current.setLength(0);
				octets = 0;
				limit = MAX_LINE_OCTETS - 1;
			}
			current.append(character);
			octets += size;
			i += Character.charCount(codePoint);
		}
		return out.append(current).toString();
	}
}
