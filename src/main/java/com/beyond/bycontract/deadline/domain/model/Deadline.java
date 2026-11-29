package com.beyond.bycontract.deadline.domain.model;

import com.beyond.bycontract.shared.exception.ConflictException;
import lombok.AllArgsConstructor;
import lombok.Getter;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

@Getter
@AllArgsConstructor
public class Deadline {

	public static final int MAX_TITLE_LENGTH = 200;
	public static final int MAX_NOTE_LENGTH = 500;

	private UUID id;
	private UUID contractId;
	// Propriétaire du contrat
	private UUID ownerId;
	private String title;
	private DeadlineType type;
	private DeadlineSource source;
	private LocalDate dueDate;
	private LocalDate reminderDate;
	private DeadlineStatus status;
	private LocalDateTime completedAt;
	// Null si la clôture est automatique
	private UUID completedBy;
	private String completionNote;
	private UUID assigneeId;
	private LocalDateTime createdAt;
	private LocalDateTime modifiedAt;

	public static Deadline system(UUID contractId, UUID ownerId, DeadlineType type, String title, LocalDate dueDate, LocalDateTime now) {
		if (type == DeadlineType.CUSTOM) {
			throw new IllegalArgumentException("Une échéance système ne peut pas être de type CUSTOM.");
		}
		return new Deadline(null, contractId, ownerId, cut(title), type, DeadlineSource.SYSTEM, dueDate, null,
				DeadlineStatus.OPEN, null, null, null, ownerId, now, now);
	}

	public static Deadline custom(UUID contractId, UUID ownerId, String title, LocalDate dueDate, LocalDate reminderDate, LocalDate today, LocalDateTime now) {
		String cleanTitle = validTitle(title);
		validateDueDate(dueDate, today);
		validateReminder(reminderDate, dueDate);
		return new Deadline(null, contractId, ownerId, cleanTitle, DeadlineType.CUSTOM, DeadlineSource.USER, dueDate, reminderDate,
				DeadlineStatus.OPEN, null, null, null, ownerId, now, now);
	}

	public boolean isOpen() {
		return status == DeadlineStatus.OPEN;
	}

	public boolean isSystem() {
		return source == DeadlineSource.SYSTEM;
	}

	// Mise à jour par la synchronisation avec le contrat
	public void reschedule(String newTitle, LocalDate newDueDate, LocalDateTime now) {
		this.title = cut(newTitle);
		this.dueDate = newDueDate;
		this.modifiedAt = now;
	}

	/**
	 * Modification par l'utilisateur. Une échéance générée par le contrat n'accepte que le rappel et le responsable.
	 */
	public void update(String newTitle, LocalDate newDueDate, LocalDate newReminderDate, UUID newAssigneeId, LocalDate today, LocalDateTime now) {
		if (!isOpen()) {
			throw new ConflictException("Seules les échéances ouvertes sont modifiables.");
		}
		if (isSystem() && (newTitle != null || newDueDate != null)) {
			throw new ConflictException("Cette échéance est générée par le contrat : seuls le rappel et le responsable sont modifiables.");
		}

		String cleanTitle = newTitle != null ? validTitle(newTitle) : this.title;
		if (newDueDate != null) {
			validateDueDate(newDueDate, today);
		}
		LocalDate finalDueDate = newDueDate != null ? newDueDate : this.dueDate;
		LocalDate finalReminder = newReminderDate != null ? newReminderDate : this.reminderDate;
		validateReminder(finalReminder, finalDueDate);

		this.title = cleanTitle;
		this.dueDate = finalDueDate;
		this.reminderDate = finalReminder;
		if (newAssigneeId != null) {
			this.assigneeId = newAssigneeId;
		}
		this.modifiedAt = now;
	}

	public void complete(UUID by, String note, LocalDateTime now) {
		if (status == DeadlineStatus.DONE) {
			return;
		}
		if (status == DeadlineStatus.DISMISSED) {
			throw new ConflictException("Cette échéance a été clôturée automatiquement : elle ne peut pas être traitée.");
		}
		if (note != null && note.length() > MAX_NOTE_LENGTH) {
			throw new IllegalArgumentException("La note ne doit pas dépasser " + MAX_NOTE_LENGTH + " caractères.");
		}

		this.status = DeadlineStatus.DONE;
		this.completedAt = now;
		this.completedBy = by;
		this.completionNote = note == null || note.isBlank() ? null : note.trim();
		this.modifiedAt = now;
	}

	// Clôture automatique : contrat expiré, résilié, archivé ou reconduit
	public void dismiss(LocalDateTime now) {
		if (!isOpen()) {
			return;
		}
		this.status = DeadlineStatus.DISMISSED;
		this.completedAt = now;
		this.completedBy = null;
		this.modifiedAt = now;
	}

	public void reopen(LocalDateTime now) {
		if (status == DeadlineStatus.OPEN) {
			return;
		}
		if (status == DeadlineStatus.DISMISSED) {
			throw new ConflictException("Une échéance clôturée automatiquement ne peut pas être rouverte.");
		}

		this.status = DeadlineStatus.OPEN;
		this.completedAt = null;
		this.completedBy = null;
		this.completionNote = null;
		this.modifiedAt = now;
	}

	private static String validTitle(String title) {
		if (title == null || title.isBlank()) {
			throw new IllegalArgumentException("Le titre est obligatoire.");
		}
		String clean = title.trim();
		if (clean.length() > MAX_TITLE_LENGTH) {
			throw new IllegalArgumentException("Le titre ne doit pas dépasser " + MAX_TITLE_LENGTH + " caractères.");
		}
		return clean;
	}

	private static void validateDueDate(LocalDate dueDate, LocalDate today) {
		if (dueDate == null) {
			throw new IllegalArgumentException("La date d'échéance est obligatoire.");
		}
		if (dueDate.isBefore(today)) {
			throw new IllegalArgumentException("La date d'échéance ne peut pas être dans le passé.");
		}
	}

	private static void validateReminder(LocalDate reminderDate, LocalDate dueDate) {
		if (reminderDate != null && reminderDate.isAfter(dueDate)) {
			throw new IllegalArgumentException("La date de rappel doit être antérieure ou égale à la date d'échéance.");
		}
	}

	// Les titres générés contiennent le nom du contrat : on les tronque plutôt que d'échouer
	private static String cut(String title) {
		return title.length() <= MAX_TITLE_LENGTH ? title : title.substring(0, MAX_TITLE_LENGTH - 1) + "…";
	}
}
