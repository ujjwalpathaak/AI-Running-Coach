package com.runningcoach;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.client.RestClient;

import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class HealthControllerTests {
	private MockRestServiceServer legacyServer;
	private MockMvc mvc;

	@BeforeEach
	void setUp() {
		RestClient.Builder builder = RestClient.builder().baseUrl("http://localhost:4000");
		legacyServer = MockRestServiceServer.bindTo(builder).build();
		mvc = MockMvcBuilders.standaloneSetup(new HealthController(builder.build())).build();
	}

	@Test
	void preservesLiveLegacyHealthFields() throws Exception {
		String response = """
				{"ok":true,"service":"adaptive-running-coach","cache":"redis",
				"engine":{"planStrategy":"race-date-static"},"googleAuthConfigured":true}
				""";
		legacyServer.expect(requestTo("http://localhost:4000/api/health"))
				.andRespond(withSuccess(response, MediaType.APPLICATION_JSON));

		mvc.perform(get("/api/health"))
				.andExpect(status().isOk())
				.andExpect(content().json(response));
		legacyServer.verify();
	}

	@Test
	void returnsUnavailableWhenLegacyHealthFails() throws Exception {
		legacyServer.expect(requestTo("http://localhost:4000/api/health"))
				.andRespond(withServerError());

		mvc.perform(get("/api/health")).andExpect(status().isServiceUnavailable());
		legacyServer.verify();
	}

	@Test
	void returnsUnavailableForIncompleteLegacyHealth() throws Exception {
		legacyServer.expect(requestTo("http://localhost:4000/api/health"))
				.andRespond(withSuccess("{\"ok\":true}", MediaType.APPLICATION_JSON));

		mvc.perform(get("/api/health")).andExpect(status().isServiceUnavailable());
		legacyServer.verify();
	}
}
