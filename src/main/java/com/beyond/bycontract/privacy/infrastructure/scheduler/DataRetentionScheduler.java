package com.beyond.bycontract.privacy.infrastructure.scheduler;

import com.beyond.bycontract.privacy.application.service.DataRetentionService;
import lombok.RequiredArgsConstructor;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DataRetentionScheduler {

	private final DataRetentionService service;

	@Scheduled(cron = "0 30 3 * * *", zone = "Europe/Paris")
	@SchedulerLock(name = "dataRetentionJob", lockAtMostFor = "PT30M", lockAtLeastFor = "PT1M")
	public void run() {
		service.applyRetention();
	}
}
