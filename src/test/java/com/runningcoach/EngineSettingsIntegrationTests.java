package com.runningcoach;

import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import com.runningcoach.service.SecretEncryptionService;

import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@EnabledIfEnvironmentVariable(named = "GARMIN_INTEGRATION_TEST", matches = "true")
@SpringBootTest(properties = "spring.sql.init.mode=never")
@Transactional
class EngineSettingsIntegrationTests {
	@Autowired JdbcTemplate jdbc;
	@Autowired WebApplicationContext context;
	private MockMvc mvc;
	private Cookie first;
	private Cookie second;
	private UUID firstId;

	@BeforeEach
	void setup() {
		mvc = MockMvcBuilders.webAppContextSetup(context).build();
		jdbc.execute("""
				CREATE TEMP TABLE athletes (
				  id uuid PRIMARY KEY, google_subject text NOT NULL, name text NOT NULL
				) ON COMMIT DROP
				""");
		jdbc.execute("""
				CREATE TEMP TABLE auth_sessions (
				  token_hash char(64) PRIMARY KEY, athlete_id uuid NOT NULL, expires_at timestamptz NOT NULL
				) ON COMMIT DROP
				""");
		jdbc.execute("""
				CREATE TEMP TABLE engine_strategy_settings (
				  athlete_id uuid NOT NULL, stage text NOT NULL, strategy_id text NOT NULL,
				  PRIMARY KEY (athlete_id, stage)
				) ON COMMIT DROP
				""");
		firstId = UUID.randomUUID();
		UUID secondId = UUID.randomUUID();
		jdbc.update("INSERT INTO athletes VALUES (?, 'first', 'First'), (?, 'second', 'Second')", firstId, secondId);
		jdbc.update("INSERT INTO auth_sessions VALUES (?, ?, NOW() + interval '1 day'), (?, ?, NOW() + interval '1 day')",
				SecretEncryptionService.hashToken("first-token"), firstId,
				SecretEncryptionService.hashToken("second-token"), secondId);
		first = new Cookie("arc_session", "first-token");
		second = new Cookie("arc_session", "second-token");
	}

	@Test
	void savesPerAthleteAndRejectsInvalidOrUntrustedUpdates() throws Exception {
		mvc.perform(get("/api/engine/settings")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/engine/settings").cookie(first)).andExpect(status().isOk())
				.andExpect(jsonPath("$.stages.length()").value(4))
				.andExpect(jsonPath("$.stages[1].selected").value("standard"))
				.andExpect(jsonPath("$.stages[1].options.length()").value(2))
				.andExpect(jsonPath("$.stages[1].options[?(@.id == 'standard')].implemented").value(hasItem(true)));
		String choices = """
				{"selections":{"GOAL_FEASIBILITY":"standard",
				"INITIAL_PLAN":"alternative","PLAN_RESYNC":"standard","PLAN_COMPLETION":"standard"}}
				""";
		mvc.perform(put("/api/engine/settings").cookie(first).contentType(MediaType.APPLICATION_JSON).content(choices))
				.andExpect(status().isForbidden());
		mvc.perform(put("/api/engine/settings").cookie(first).header("Origin", "http://localhost:5173")
				.contentType(MediaType.APPLICATION_JSON).content(choices))
				.andExpect(status().isOk()).andExpect(jsonPath("$.stages[1].selected").value("alternative"));
		mvc.perform(get("/api/engine/settings").cookie(second)).andExpect(status().isOk())
				.andExpect(jsonPath("$.stages[1].selected").value("standard"));
		mvc.perform(put("/api/engine/settings").cookie(first).header("Origin", "http://localhost:5173")
				.contentType(MediaType.APPLICATION_JSON).content(choices.replace("alternative", "missing")))
				.andExpect(status().isBadRequest());
		assertEquals("alternative", jdbc.queryForObject("""
				SELECT strategy_id FROM engine_strategy_settings WHERE athlete_id = ? AND stage = 'INITIAL_PLAN'
				""", String.class, firstId));
	}
}
