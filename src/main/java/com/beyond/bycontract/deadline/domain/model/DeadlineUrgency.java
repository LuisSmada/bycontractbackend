package com.beyond.bycontract.deadline.domain.model;

import java.time.LocalDate;

public enum DeadlineUrgency {
	OVERDUE,
	URGENT,
	UPCOMING,
	LATER;

	// Plage de dates d'échéance correspondant à cette urgence (bornes incluses), null si la borne n'existe pas
	public LocalDate earliestDueDate(LocalDate today) {
		return switch (this) {
			case OVERDUE -> null;
			case URGENT -> today;
			case UPCOMING -> today.plusDays(31);
			case LATER -> today.plusDays(91);
		};
	}

	public LocalDate latestDueDate(LocalDate today) {
		return switch (this) {
			case OVERDUE -> today.minusDays(1);
			case URGENT -> today.plusDays(30);
			case UPCOMING -> today.plusDays(90);
			case LATER -> null;
		};
	}

	/**
	 * daysLeft &lt; 0 : OVERDUE ; 0 à 30 : URGENT ; 31 à 90 : UPCOMING ; au-delà : LATER.
	 */
	public static DeadlineUrgency fromDaysLeft(long daysLeft) {
		if (daysLeft < 0) {
			return OVERDUE;
		}
		if (daysLeft <= 30) {
			return URGENT;
		}
		if (daysLeft <= 90) {
			return UPCOMING;
		}
		return LATER;
	}
}
