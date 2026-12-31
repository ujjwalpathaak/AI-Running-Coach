package com.runningcoach;

import java.sql.Connection;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceUtils;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import com.runningcoach.dto.garmin.GarminRunResponse;
import com.runningcoach.engine.EngineStrategy;
import com.runningcoach.engine.Outcome;
import com.runningcoach.engine.completion.PlanAssessment;
import com.runningcoach.engine.completion.PlanCompletionInput;
import com.runningcoach.engine.completion.PlanCompletionStrategy;
import com.runningcoach.engine.fitnessprofile.RunSample;
import com.runningcoach.engine.goalfeasibility.GoalFeasibilityInput;
import com.runningcoach.engine.goalfeasibility.GoalFeasibilityStrategy;
import com.runningcoach.engine.goalfeasibility.GoalTargets;
import com.runningcoach.engine.initialplan.InitialPlanInput;
import com.runningcoach.engine.initialplan.InitialPlanStrategy;
import com.runningcoach.engine.initialplan.PlanSchedule;
import com.runningcoach.engine.resync.PlanResyncInput;
import com.runningcoach.engine.resync.PlanResyncResult;
import com.runningcoach.engine.resync.PlanResyncStrategy;
import com.runningcoach.service.GarminApiClient;
import com.runningcoach.service.SecretEncryptionService;

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@EnabledIfEnvironmentVariable(named = "GARMIN_INTEGRATION_TEST", matches = "true")
@SpringBootTest(properties = {
		"GARMIN_KEY_ENCRYPTION_KEY=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
		"spring.sql.init.mode=never"
})
@Transactional
class TrainingFlowIntegrationTests {
	@Autowired JdbcTemplate jdbc;
	@Autowired DataSource dataSource;
	@Autowired WebApplicationContext context;
	@Autowired SecretEncryptionService encryption;
	@MockitoBean GarminApiClient garmin;
	private MockMvc mvc;
	private final Cookie cookie = new Cookie("arc_session", "flow-token");
	private final UUID athleteId = UUID.randomUUID();

	@BeforeEach
	void setup() {
		mvc = MockMvcBuilders.webAppContextSetup(context).build();
		String schema = "test_schema_" + UUID.randomUUID().toString().replace("-", "");
		jdbc.execute("CREATE SCHEMA " + schema);
		jdbc.execute("SET LOCAL search_path TO " + schema + ", public");
		Connection connection = DataSourceUtils.getConnection(dataSource);
		ScriptUtils.executeSqlScript(connection, new ClassPathResource("schema.sql"));
		jdbc.update("INSERT INTO athletes (id, google_subject, name) VALUES (?, 'flow', 'Flow')", athleteId);
		jdbc.update("INSERT INTO auth_sessions VALUES (?, ?, NOW() + interval '1 day')",
				SecretEncryptionService.hashToken("flow-token"), athleteId);
		jdbc.update("INSERT INTO garmin_connections (athlete_id, encrypted_api_key) VALUES (?, ?)",
				athleteId, encryption.encrypt("test-key"));

		String startTime = Instant.now().minus(1, ChronoUnit.DAYS).toString();
		when(garmin.getRuns(any(), any(), any())).thenReturn(List.of(
				new GarminRunResponse("run-6k", "Run", startTime, 6, 1920, 320.0, 155, "running"),
				new GarminRunResponse("run-3k", "Run", startTime, 3, 900, 300.0, 150, "running")));
		when(garmin.requestToken("test-key")).thenReturn("token");
		when(garmin.getSamples("token", "run-6k"))
				.thenThrow(new GarminApiClient.GarminApiException(502, "Down", null))
				.thenReturn(List.of(new RunSample(1000, 420, 120), new RunSample(6000, 1920, 160)));
	}

	@Test
	void runsEachStageOnItsTrigger() throws Exception {
		choose("test");
		send("/api/engine/goals", goal("Race", 30)).andExpect(status().isUnprocessableContent());

		send("/api/engine/fitness-profile", "").andExpect(status().isOk())
				.andExpect(jsonPath("$.syncError").isNotEmpty())
				.andExpect(jsonPath("$.profile.distances[0].best").value(nullValue()));
		// The failed run is fetched again; a successful one is not.
		send("/api/engine/fitness-profile", "").andExpect(jsonPath("$.syncError").value(nullValue()));
		send("/api/engine/fitness-profile", "").andExpect(status().isOk());
		verify(garmin, times(2)).getSamples("token", "run-6k");
		verify(garmin, never()).getSamples("token", "run-3k");
		mvc.perform(get("/api/engine/fitness-profile").cookie(cookie))
				.andExpect(jsonPath("$.profile.distances.length()").value(5))
				.andExpect(jsonPath("$.profile.distances[0].label").value("5K"))
				.andExpect(jsonPath("$.profile.distances[0].best.timeSec").value(1500))
				.andExpect(jsonPath("$.profile.distances[0].best.paceSecPerKm").value(300))
				.andExpect(jsonPath("$.profile.distances[0].median.avgHr").value(160))
				.andExpect(jsonPath("$.profile.distances[1].best").value(nullValue()));
		send("/api/engine/goals", goal("Too hard", 30)).andExpect(status().isUnprocessableContent())
				.andExpect(jsonPath("$.error").value("Goal rejected."));
		assertEquals(0, count("engine_plans"));

		send("/api/engine/goals", goal("Race", 30)).andExpect(status().isOk())
				.andExpect(jsonPath("$.targets.targetPaceSecPerKm").value(300))
				.andExpect(jsonPath("$.schedule.weeks[0].focus").value("initial"))
				.andExpect(jsonPath("$.schedule.weeks[0].sessions[0].title").value("Long"))
				.andExpect(jsonPath("$.schedule.weeks[0].sessions[0].distanceKm").value(12.5))
				.andExpect(jsonPath("$.schedule.weeks[0].sessions[1].title").value("Rest"))
				.andExpect(jsonPath("$.schedule.weeks[0].sessions[1].distanceKm").value(nullValue()))
				.andExpect(jsonPath("$.schedule.weeks[1].sessions.length()").value(0));
		send("/api/engine/goals", goal("Race", 30)).andExpect(status().isUnprocessableContent());

		send("/api/engine/plan/sync", "").andExpect(status().isOk());
		assertEquals(0, count("engine_plan_resyncs"));

		jdbc.update("UPDATE engine_plans SET created_at = created_at - interval '8 days'");
		send("/api/engine/plan/sync", "").andExpect(jsonPath("$.plan.schedule.weeks[0].focus").value("resynced"));
		send("/api/engine/plan/sync", "").andExpect(status().isOk());
		assertEquals(1, count("engine_plan_resyncs"));

		jdbc.update("UPDATE engine_plans SET race_date = ?", LocalDate.now(ZoneOffset.UTC).plusDays(1));
		send("/api/engine/plan/sync", "").andExpect(jsonPath("$.plan.completion.assessment.summary").value("Done"))
				.andExpect(jsonPath("$.plan.completion.startingProfile.distances[0].best.timeSec").value(1500))
				.andExpect(jsonPath("$.plan.completion.currentProfile.distances[0].best.timeSec").value(1500));

		send("/api/engine/plan/end", "").andExpect(status().isOk());
		send("/api/engine/plan/sync", "").andExpect(jsonPath("$.plan").doesNotExist());
	}

	@Test
	void reportsPlaceholdersAsUnavailableWithoutSavingAnything() throws Exception {
		send("/api/engine/fitness-profile", "").andExpect(status().isOk());
		send("/api/engine/goals", goal("Race", 30)).andExpect(status().isNotImplemented())
				.andExpect(jsonPath("$.error").value("This training step is not available yet."));
		assertEquals(0, count("engine_plans"));
	}

	private void choose(String strategyId) {
		for (String stage : List.of("GOAL_FEASIBILITY", "INITIAL_PLAN", "PLAN_RESYNC", "PLAN_COMPLETION")) {
			jdbc.update("INSERT INTO engine_strategy_settings VALUES (?, ?, ?)", athleteId, stage, strategyId);
		}
	}

	private ResultActions send(String path, String body) throws Exception {
		return mvc.perform(post(path).cookie(cookie).header("Origin", "http://localhost:5173")
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private static String goal(String title, int days) {
		return """
				{"title":"%s","raceDistanceKm":10,"targetTimeSec":3000,"raceDate":"%s","runningDaysPerWeek":3}
				""".formatted(title, LocalDate.now(ZoneOffset.UTC).plusDays(days));
	}

	private int count(String table) {
		return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
	}

	private static PlanSchedule schedule(String focus) {
		LocalDate today = LocalDate.now(ZoneOffset.UTC);
		return new PlanSchedule(List.of(
				new PlanSchedule.Week(1, today, focus, List.of(
						new PlanSchedule.Session(today, "LONG", "Long", "Steady", 12.5, 360),
						new PlanSchedule.Session(today, "REST", "Rest", "Off", null, null))),
				new PlanSchedule.Week(2, today.plusWeeks(1), focus, List.of())));
	}

	private abstract static class Fake<I, O> implements EngineStrategy<I, O> {
		@Override public String id() { return "test"; }
		@Override public String name() { return "Test"; }
		@Override public boolean implemented() { return true; }
	}

	@TestConfiguration
	static class FakeStrategies {
		@Bean
		GoalFeasibilityStrategy feasibility() {
			class Strategy extends Fake<GoalFeasibilityInput, Outcome<GoalTargets>> implements GoalFeasibilityStrategy {
				@Override public Outcome<GoalTargets> execute(GoalFeasibilityInput input) {
					return input.goal().title().equals("Too hard") ? Outcome.rejected("Goal rejected.")
							: Outcome.accepted(new GoalTargets(300, 2, 60, 4));
				}
			}
			return new Strategy();
		}

		@Bean
		InitialPlanStrategy initialPlan() {
			class Strategy extends Fake<InitialPlanInput, PlanSchedule> implements InitialPlanStrategy {
				@Override public PlanSchedule execute(InitialPlanInput input) {
					return schedule("initial");
				}
			}
			return new Strategy();
		}

		@Bean
		PlanResyncStrategy resync() {
			class Strategy extends Fake<PlanResyncInput, PlanResyncResult> implements PlanResyncStrategy {
				@Override public PlanResyncResult execute(PlanResyncInput input) {
					return new PlanResyncResult(schedule("resynced"),
							List.of(new PlanResyncResult.Change(input.today(), "Adjusted")));
				}
			}
			return new Strategy();
		}

		@Bean
		PlanCompletionStrategy completion() {
			class Strategy extends Fake<PlanCompletionInput, PlanAssessment> implements PlanCompletionStrategy {
				@Override public PlanAssessment execute(PlanCompletionInput input) {
					return new PlanAssessment("Done", List.of());
				}
			}
			return new Strategy();
		}
	}
}
