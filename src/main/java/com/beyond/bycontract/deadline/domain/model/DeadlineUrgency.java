package com.beyond.bycontract.deadline.domain.model;

public enum DeadlineUrgency {
	OVERDUE,
	URGENT,
	UPCOMING,
	LATER;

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
