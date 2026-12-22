package com.beyond.bycontract.support.infrastructure.scheduler;

import com.beyond.bycontract.support.application.service.SupportMessageDispatcher;
import lombok.RequiredArgsConstructor;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDateTime;

@Component
@RequiredArgsConstructor
public class SupportMessageScheduler {

	private final SupportMessageDispatcher dispatcher;
	private final Clock clock;

	// Reprend les messages non livrés (service d'e-mail en panne, arrêt du serveur avant l'envoi)
	@Scheduled(cron = "0 */5 * * * *", zone = "Europe/Paris")
	@SchedulerLock(name = "supportMessageRetryJob", lockAtMostFor = "PT10M", lockAtLeastFor = "PT30S")
	public void retryUndelivered() {
		dispatcher.dispatchDue(LocalDateTime.now(clock));
	}
}
