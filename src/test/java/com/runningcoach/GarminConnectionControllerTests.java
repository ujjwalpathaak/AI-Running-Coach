package com.runningcoach;

import jakarta.servlet.http.Cookie;
import java.util.UUID;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.context.WebApplicationContext;

import com.runningcoach.filter.SessionAuthenticationFilter;
import com.runningcoach.model.AthleteSession;
import com.runningcoach.service.GarminService;
import com.runningcoach.service.GarminApiClient.GarminApiException;
import com.runningcoach.service.SecretEncryptionService.MissingEncryptionKeyException;
import com.runningcoach.service.GarminService.InvalidKeyException;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
class GarminConnectionControllerTests {
	@MockitoBean
	private GarminService connections;
	@Autowired
	private SessionAuthenticationFilter authenticationFilter;
	@Autowired
	private WebApplicationContext context;
	private final AthleteSession session = new AthleteSession(UUID.randomUUID(), "subject");
	private MockMvc mvc;

	@BeforeEach
	void setup() {
		mvc = MockMvcBuilders.webAppContextSetup(context)
				.addFilters(authenticationFilter).build();
		when(connections.authenticate("session")).thenReturn(Optional.of(session));
	}

	@Test
	void connectsAuthenticatedUser() throws Exception {
		when(connections.connect(session, "key")).thenReturn("2026-01-01T00:00:00.000Z");
		mvc.perform(put("/api/garmin/connection").header("Origin", "http://localhost:5173")
				.cookie(new Cookie("arc_session", "session")).contentType(MediaType.APPLICATION_JSON)
				.content("{\"apiKey\":\"key\"}"))
				.andExpect(status().isOk())
				.andExpect(content().json("{\"connected\":true,\"connectedAt\":\"2026-01-01T00:00:00.000Z\"}", true));
	}

	@Test
	void returnsDisconnectResult() throws Exception {
		when(connections.disconnect(session)).thenReturn(true);
		mvc.perform(delete("/api/garmin/connection").cookie(new Cookie("arc_session", "session")))
				.andExpect(status().isOk())
				.andExpect(content().json("{\"disconnected\":true}", true));
	}

	@Test
	void allowsCrossOriginPreflightWithCredentials() throws Exception {
		mvc.perform(options("/api/garmin/connection")
				.header("Origin", "https://example.test")
				.header("Access-Control-Request-Method", "PUT")
				.header("Access-Control-Request-Headers", "content-type"))
				.andExpect(status().isOk())
				.andExpect(header().string("Access-Control-Allow-Origin", "https://example.test"))
				.andExpect(header().string("Access-Control-Allow-Credentials", "true"));
	}

	@Test
	void allowsCrossOriginAndStillRequiresSession() throws Exception {
		mvc.perform(delete("/api/garmin/connection").header("Origin", "https://example.test"))
				.andExpect(status().isUnauthorized())
				.andExpect(header().string("Access-Control-Allow-Origin", "https://example.test"))
				.andExpect(jsonPath("$.code").value("SESSION_REQUIRED"));
	}

	@Test
	void rejectsExpiredSession() throws Exception {
		when(connections.authenticate("expired")).thenReturn(Optional.empty());
		mvc.perform(delete("/api/garmin/connection").header("Origin", "http://localhost:5173")
				.cookie(new Cookie("arc_session", "expired")))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("SESSION_REQUIRED"));
	}

	@Test
	void reportsRedisFailure() throws Exception {
		when(connections.disconnect(session)).thenThrow(new RedisConnectionFailureException("unavailable"));
		mvc.perform(delete("/api/garmin/connection").header("Origin", "http://localhost:5173")
				.cookie(new Cookie("arc_session", "session")))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.error").value("Something went wrong. Please try again."));
	}

	@Test
	void hidesEncryptionConfigurationFailure() throws Exception {
		when(connections.connect(session, "key")).thenThrow(new MissingEncryptionKeyException("secret configuration"));
		mvc.perform(put("/api/garmin/connection").cookie(new Cookie("arc_session", "session"))
				.contentType(MediaType.APPLICATION_JSON).content("{\"apiKey\":\"key\"}"))
				.andExpect(status().isServiceUnavailable())
				.andExpect(content().json("{\"error\":\"Something went wrong. Please try again.\"}", true));
	}

	@Test
	void hidesGarminBackendFailure() throws Exception {
		when(connections.connect(session, "key")).thenThrow(new GarminApiException(502, "internal Garmin failure", null));
		mvc.perform(put("/api/garmin/connection").cookie(new Cookie("arc_session", "session"))
				.contentType(MediaType.APPLICATION_JSON).content("{\"apiKey\":\"key\"}"))
				.andExpect(status().isBadGateway())
				.andExpect(content().json("{\"error\":\"Something went wrong. Please try again.\"}", true));
	}

	@Test
	void explainsRejectedGarminKey() throws Exception {
		when(connections.connect(session, "key")).thenThrow(new GarminApiException(400, "internal detail", null));
		mvc.perform(put("/api/garmin/connection").cookie(new Cookie("arc_session", "session"))
				.contentType(MediaType.APPLICATION_JSON).content("{\"apiKey\":\"key\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(content().json("{\"error\":\"Garmin rejected this Personal API key.\"}", true));
	}

	@Test
	void hidesAuthenticationDatabaseFailure() throws Exception {
		when(connections.authenticate("session")).thenThrow(new CannotGetJdbcConnectionException("database details"));
		mvc.perform(get("/api/garmin/status").cookie(new Cookie("arc_session", "session")))
				.andExpect(status().isServiceUnavailable())
				.andExpect(content().json("{\"error\":\"Something went wrong. Please try again.\"}", true));
	}

	@Test
	void rejectsNonStringKey() throws Exception {
		when(connections.connect(session, null)).thenThrow(new InvalidKeyException("Garmin Personal API key is required."));
		for (String body : new String[] {"{\"apiKey\":1}", "{\"apiKey\":true}", "{\"apiKey\":{}}",
				"{\"apiKey\":[]}", "{\"apiKey\":null}", "{}"}) {
			mvc.perform(put("/api/garmin/connection").header("Origin", "http://localhost:5173")
					.cookie(new Cookie("arc_session", "session"))
					.contentType(MediaType.APPLICATION_JSON).content(body))
					.andExpect(status().isBadRequest())
					.andExpect(content().json("{\"error\":\"Garmin Personal API key is required.\"}", true));
		}
	}

	@Test
	void publicHealthRemainsAccessible() throws Exception {
		mvc.perform(get("/api/health")).andExpect(status().isOk());
	}

	@Test
	void unauthenticatedRequestIsRejectedBeforeBodyParsing() throws Exception {
		mvc.perform(put("/api/garmin/connection").contentType(MediaType.APPLICATION_JSON).content("{"))
				.andExpect(status().isUnauthorized())
				.andExpect(jsonPath("$.code").value("SESSION_REQUIRED"));
	}
}
