package com.runningcoach;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Connection;
import java.util.UUID;

import javax.sql.DataSource;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import com.runningcoach.service.GeminiClient;
import com.runningcoach.service.SecretEncryptionService;

@EnabledIfEnvironmentVariable(named = "AI_INTEGRATION_TEST", matches = "true")
@SpringBootTest(properties = {
		"spring.sql.init.mode=never",
		"GEMINI_KEY_ENCRYPTION_KEY=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
})
@Transactional
class AiCoachIntegrationTests {
	@Autowired JdbcTemplate jdbc;
	@Autowired DataSource dataSource;
	@Autowired WebApplicationContext context;
	@MockitoBean GeminiClient gemini;
	private final UUID athlete = UUID.randomUUID();
	private final UUID other = UUID.randomUUID();
	private final Cookie cookie = new Cookie("arc_session", "ai-test-session");
	private MockMvc mvc;

	@BeforeEach
	void setup() {
		mvc = MockMvcBuilders.webAppContextSetup(context).build();
		String schema = "test_ai_" + UUID.randomUUID().toString().replace("-", "");
		jdbc.execute("CREATE SCHEMA " + schema);
		jdbc.execute("SET LOCAL search_path TO " + schema + ", public");
		Connection connection = DataSourceUtils.getConnection(dataSource);
		ScriptUtils.executeSqlScript(connection, new ClassPathResource("schema.sql"));
		jdbc.update("INSERT INTO athletes (id, google_subject, name) VALUES (?, 'ai-test', 'Runner'), (?, 'other', 'Other')",
				athlete, other);
		jdbc.update("INSERT INTO auth_sessions (token_hash, athlete_id, expires_at) VALUES (?, ?, NOW() + interval '1 day')",
				SecretEncryptionService.hashToken("ai-test-session"), athlete);
		jdbc.update("""
				INSERT INTO run_activities (athlete_id, external_activity_id, name, start_time, distance_km, duration_sec, avg_hr)
				VALUES (?, 'my-run', 'Mine', '2026-04-01T10:00:00Z', 5, 1800, 150),
				       (?, 'other-run', 'Other', '2026-04-01T10:00:00Z', 8, 2400, 160)
				""", athlete, other);
		when(gemini.generate(eq("test-key"), anyString())).thenReturn("Saved-data answer.");
	}

	@Test
	void persistsKeysAndKeepsRunContextAndDisconnectAthleteScoped() throws Exception {
		mvc.perform(put("/api/engine/ai/connection").cookie(cookie).header("Origin", "http://localhost:5173")
				.contentType(MediaType.APPLICATION_JSON).content("{\"apiKey\":\"test-key\"}"))
				.andExpect(status().isOk());
		String encrypted = jdbc.queryForObject("SELECT encrypted_api_key FROM gemini_connections WHERE athlete_id = ?",
				String.class, athlete);
		assertNotEquals("test-key", encrypted);
		assertEquals("test-key", new SecretEncryptionService("aa".repeat(32), "GEMINI_KEY_ENCRYPTION_KEY")
				.decrypt(encrypted));
		jdbc.update("INSERT INTO gemini_connections (athlete_id, encrypted_api_key) VALUES (?, ?)", other, "other-secret");
		mvc.perform(get("/api/engine/ai/connection").cookie(cookie))
				.andExpect(status().isOk()).andExpect(jsonPath("$.connected").value(true));
		chat("other-run").andExpect(status().isBadRequest());
		chat("my-run").andExpect(status().isOk()).andExpect(jsonPath("$.answer").value("Saved-data answer."));
		mvc.perform(delete("/api/engine/ai/connection").cookie(cookie).header("Origin", "http://localhost:5173"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.disconnected").value(true));
		assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM gemini_connections WHERE athlete_id = ?", Integer.class, other));
		assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM gemini_connections WHERE athlete_id = ?", Integer.class, athlete));
	}

	private org.springframework.test.web.servlet.ResultActions chat(String runId) throws Exception {
		return mvc.perform(post("/api/engine/ai/chat").cookie(cookie).header("Origin", "http://localhost:5173")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"question\":\"Explain\",\"type\":\"run\",\"reference\":\"" + runId + "\",\"consent\":true}"));
	}
}
