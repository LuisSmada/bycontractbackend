package com.beyond.bycontract.shared;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Route de santé consultée par la plateforme d'hébergement : publique, sans détail, et rien d'autre n'est exposé. */
@SpringBootTest
@AutoConfigureMockMvc
class HealthEndpointIntegrationTest {

	@Autowired
	private MockMvc mvc;

	@Test
	void healthIsPublicAndOnlySaysUp() throws Exception {
		mvc.perform(get("/actuator/health"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.status").value("UP"))
				.andExpect(jsonPath("$.components").doesNotExist())
				.andExpect(content().string(not(containsString("postgres"))));
	}

	@Test
	void everyOtherActuatorEndpointStaysClosed() throws Exception {
		for (String path : new String[]{"/actuator", "/actuator/env", "/actuator/beans", "/actuator/heapdump", "/actuator/metrics", "/actuator/info"}) {
			mvc.perform(get(path)).andExpect(status().is4xxClientError());
		}
	}
}
