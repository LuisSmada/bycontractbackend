package com.beyond.bycontract.shared.config;

import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import net.javacrumbs.shedlock.spring.annotation.EnableSchedulerLock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.time.Clock;
import java.time.ZoneId;

@Configuration
// Verrou maximal si une instance plante en pleine exécution : la tâche pourra repartir ensuite
@EnableSchedulerLock(defaultLockAtMostFor = "PT30M")
public class SchedulingSupportConfig {

	// Fuseau métier : "aujourd'hui" et les échéances sont toujours calculés à Paris, quel que soit le fuseau du serveur
	public static final ZoneId BUSINESS_ZONE = ZoneId.of("Europe/Paris");

	@Bean
	public Clock clock() {
		return Clock.system(BUSINESS_ZONE);
	}

	@Bean
	public LockProvider lockProvider(DataSource dataSource) {
		return new JdbcTemplateLockProvider(JdbcTemplateLockProvider.Configuration.builder()
				.withJdbcTemplate(new JdbcTemplate(dataSource))
				.usingDbTime()
				.build());
	}
}
