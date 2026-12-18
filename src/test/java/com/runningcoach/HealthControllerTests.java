package com.runningcoach;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class HealthControllerTests {
	@Test
	void reportsApplicationHealth() throws Exception {
		MockMvcBuilders.standaloneSetup(new HealthController()).build()
				.perform(get("/api/health"))
				.andExpect(status().isOk())
				.andExpect(content().json("{\"ok\":true,\"service\":\"adaptive-running-coach\"}"));
	}
}
