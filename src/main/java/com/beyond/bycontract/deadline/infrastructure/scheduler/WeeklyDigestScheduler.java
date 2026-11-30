package com.beyond.bycontract.deadline.infrastructure.scheduler;

import com.beyond.bycontract.deadline.application.service.WeeklyDigestService;
import lombok.RequiredArgsConstructor;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;

@Component
@RequiredArgsConstructor
public class WeeklyDigestScheduler {

	private final WeeklyDigestService service;
	private final Clock clock;

	// Chaque lundi à 08:00 ; le verrou garantit qu'une seule instance envoie les emails
	@Scheduled(cron = "0 0 8 * * MON", zone = "Europe/Paris")
	@SchedulerLock(name = "weeklyDigestJob", lockAtMostFor = "PT30M", lockAtLeastFor = "PT10M")
	public void run() {
		service.sendDigests(LocalDate.now(clock));
	}
}
