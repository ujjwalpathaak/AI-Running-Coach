package com.runningcoach;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.runningcoach.dto.garmin.GarminRunResponse;
import com.runningcoach.engine.EngineRepository;
import com.runningcoach.engine.SavedPlan;
import com.runningcoach.engine.StrategySelection;
import com.runningcoach.engine.fitnessprofile.FitnessProfile;
import com.runningcoach.engine.goalfeasibility.Goal;
import com.runningcoach.engine.goalfeasibility.GoalTargets;
import com.runningcoach.engine.initialplan.PlanSchedule;
import com.runningcoach.engine.resync.PlanResyncHistory;
import com.runningcoach.engine.resync.PlanResyncResult;
import com.runningcoach.model.AthleteSession;
import com.runningcoach.repository.GeminiRepository;
import com.runningcoach.service.AuthService;
import com.runningcoach.service.GarminRunsService;
import com.runningcoach.service.GeminiClient;
import com.runningcoach.service.GeminiClient.GeminiException;
import com.runningcoach.service.SecretEncryptionService;

@SpringBootTest(properties = {
		"spring.sql.init.mode=never",
		"GEMINI_KEY_ENCRYPTION_KEY=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
})
class AiCoachHttpTests {
	@MockitoBean AuthService auth;
	@MockitoBean GeminiRepository connections;
	@MockitoBean GeminiClient gemini;
	@MockitoBean EngineRepository engine;
	@MockitoBean GarminRunsService runs;
	@Autowired WebApplicationContext context;
	private final UUID athleteId = UUID.randomUUID();
	private final UUID planId = UUID.randomUUID();
	private final Cookie cookie = new Cookie("arc_session", "session");
	private final SecretEncryptionService encryption = new SecretEncryptionService("aa".repeat(32), "GEMINI_KEY_ENCRYPTION_KEY");
	private MockMvc mvc;

	@BeforeEach
	void setup() {
		mvc = MockMvcBuilders.webAppContextSetup(context).build();
		when(auth.authenticate("session")).thenReturn(Optional.of(new AthleteSession(athleteId, "subject", "Runner")));
		when(connections.findKey(athleteId)).thenReturn(Optional.of(encryption.encrypt("test-key")));
		when(gemini.generate(eq("test-key"), anyString())).thenReturn("Saved-data answer.");
	}

	@Test
	void requiresSessionAndAllowedOriginIncludingDeletePreflight() throws Exception {
		mvc.perform(get("/api/engine/ai/connection")).andExpect(status().isUnauthorized());
		mvc.perform(delete("/api/engine/ai/connection").cookie(cookie).header("Origin", "https://other.example"))
				.andExpect(status().isForbidden());
		mvc.perform(options("/api/engine/ai/connection").header("Origin", "http://localhost:5173")
				.header("Access-Control-Request-Method", "DELETE"))
				.andExpect(status().isOk())
				.andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
	}

	@Test
	void verifiesBeforeSavingEncryptedKeyAndNeverReturnsIt() throws Exception {
		mvc.perform(put("/api/engine/ai/connection").cookie(cookie).header("Origin", "http://localhost:5173")
				.contentType(MediaType.APPLICATION_JSON).content("{\"apiKey\":\"test-key\"}"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.connected").value(true))
				.andExpect(jsonPath("$.apiKey").doesNotExist());
		ArgumentCaptor<String> saved = ArgumentCaptor.forClass(String.class);
		verify(gemini).generate("test-key", "Reply with OK.");
		verify(connections).saveKey(eq(athleteId), saved.capture());
		assertNotEquals("test-key", saved.getValue());
		assertEquals("test-key", encryption.decrypt(saved.getValue()));
	}

	@Test
	void failedVerificationDoesNotReplaceSavedKey() throws Exception {
		when(gemini.generate("test-key", "Reply with OK."))
				.thenThrow(new GeminiException(400, "Gemini rejected the key or model access."));
		mvc.perform(put("/api/engine/ai/connection").cookie(cookie).header("Origin", "http://localhost:5173")
				.contentType(MediaType.APPLICATION_JSON).content("{\"apiKey\":\"test-key\"}"))
				.andExpect(status().isBadRequest());
		verify(connections, never()).saveKey(any(), anyString());
	}

	@Test
	void rejectsNonStringKeysBeforeProviderVerification() throws Exception {
		for (String key : List.of("123", "true", "{}", "[]", "null")) {
			mvc.perform(put("/api/engine/ai/connection").cookie(cookie).header("Origin", "http://localhost:5173")
					.contentType(MediaType.APPLICATION_JSON).content("{\"apiKey\":" + key + "}"))
					.andExpect(status().isBadRequest());
		}
		verify(gemini, never()).generate(anyString(), anyString());
	}

	@Test
	void rejectsRequestsWithoutConsentBeforeReadingOrSendingData() throws Exception {
		for (String consent : List.of("false", "\"true\"", "null")) {
			chat("{\"question\":\"Hello\",\"type\":\"general\",\"consent\":" + consent + "}")
					.andExpect(status().isBadRequest()).andExpect(jsonPath("$.error").value(
							"Consent is required before sending data to Gemini."));
		}
		verify(connections, never()).findKey(any());
		verify(gemini, never()).generate(anyString(), anyString());
		verify(runs, never()).storedRuns(any());
	}

	@Test
	void generalQuestionUsesOnlyAthleteStoredDataAndSelectedDateRange() throws Exception {
		when(engine.findPlan(athleteId)).thenReturn(Optional.empty());
		when(engine.findProfile(athleteId)).thenReturn(Optional.empty());
		when(runs.storedRuns(athleteId)).thenReturn(List.of(
				run("in-range", "2026-04-04T12:00:00Z", 5),
				run("outside-range", "2026-03-01T12:00:00Z", 10)));
		chat("""
				{"question":"How did I do?","type":"general","startDate":"2026-04-01",
				 "endDate":"2026-04-30","consent":true,"history":[]}
				""")
				.andExpect(status().isOk()).andExpect(jsonPath("$.answer").value("Saved-data answer."))
				.andExpect(jsonPath("$.sources[0]").value("Stored runs from 2026-04-01 to 2026-04-30 (1)"));
		ArgumentCaptor<String> input = ArgumentCaptor.forClass(String.class);
		verify(gemini).generate(eq("test-key"), input.capture());
		assertTrue(input.getValue().contains("in-range"));
		assertTrue(input.getValue().contains("\"totalDistanceKm\":5.0"));
		assertFalse(input.getValue().contains("outside-range"));
		verify(runs).storedRuns(athleteId);
		verify(engine).findPlan(athleteId);
	}

	@Test
	void limitsIndividualRunsButCalculatesTotalsAcrossTheWholeSelectedRange() throws Exception {
		when(runs.storedRuns(athleteId)).thenReturn(IntStream.range(0, 101)
				.mapToObj(index -> run("run-" + index, "2026-04-04T12:00:00Z", 5)).toList());
		chat("""
				{"question":"Summarize","startDate":"2026-04-01","endDate":"2026-04-30","consent":true}
				""").andExpect(status().isOk()).andExpect(jsonPath("$.sources[0]")
						.value("Stored runs from 2026-04-01 to 2026-04-30 (101; latest 100 included)"));
		ArgumentCaptor<String> input = ArgumentCaptor.forClass(String.class);
		verify(gemini).generate(eq("test-key"), input.capture());
		assertTrue(input.getValue().contains("\"totalRuns\":101"));
		assertTrue(input.getValue().contains("\"totalDistanceKm\":505.0"));
		assertTrue(input.getValue().contains("\"truncated\":true"));
		assertFalse(input.getValue().contains("\"id\":\"run-100\""));
	}

	@Test
	void selectedWorkoutAndResyncCannotReadAnotherPlan() throws Exception {
		when(engine.findPlan(athleteId)).thenReturn(Optional.of(plan()));
		for (String type : List.of("workout", "resync")) {
			chat("{\"question\":\"Explain\",\"type\":\"" + type
					+ "\",\"reference\":\"2026-04-01\",\"planId\":\"" + UUID.randomUUID()
					+ "\",\"consent\":true}").andExpect(status().isBadRequest());
		}
		verify(gemini, never()).generate(anyString(), anyString());
	}

	@Test
	void explainsSelectedWorkout() throws Exception {
		when(engine.findPlan(athleteId)).thenReturn(Optional.of(plan()));
		chat("{\"question\":\"Explain\",\"type\":\"workout\",\"reference\":\"2026-04-01\","
				+ "\"planId\":\"" + planId + "\",\"consent\":true}")
				.andExpect(status().isOk()).andExpect(jsonPath("$.sources[0]")
						.value("Current goal and saved workout on 2026-04-01"));
		ArgumentCaptor<String> input = ArgumentCaptor.forClass(String.class);
		verify(gemini).generate(eq("test-key"), input.capture());
		assertTrue(input.getValue().contains("Easy workout"));
		assertFalse(input.getValue().contains("Later workout"));
	}

	@Test
	void explainsOnlyRecordedResyncFacts() throws Exception {
		when(engine.findPlan(athleteId)).thenReturn(Optional.of(plan()));
		when(engine.resyncHistory(planId)).thenReturn(List.of(new PlanResyncHistory(LocalDate.parse("2026-04-01"),
				Instant.parse("2026-04-01T00:00:00Z"), 20.0, 10.0, 20,
				List.of(new PlanResyncResult.Change(LocalDate.parse("2026-04-02"), 5.0, 4.0, "Recorded reason")))));
		chat("{\"question\":\"Why?\",\"type\":\"resync\",\"reference\":\"2026-04-01\","
				+ "\"planId\":\"" + planId + "\",\"consent\":true}").andExpect(status().isOk());
		ArgumentCaptor<String> input = ArgumentCaptor.forClass(String.class);
		verify(gemini).generate(eq("test-key"), input.capture());
		assertTrue(input.getValue().contains("Recorded reason"));
		assertFalse(input.getValue().contains("matchedRuns"));
	}

	@Test
	void analyzesOnlySelectedRunAndRejectsOtherAthletesRun() throws Exception {
		when(runs.storedRuns(athleteId)).thenReturn(List.of(run("my-run", "2026-04-01T00:00:00Z", 5)));
		chat("{\"question\":\"Analyze\",\"type\":\"run\",\"reference\":\"other-run\",\"consent\":true}")
				.andExpect(status().isBadRequest());
		chat("{\"question\":\"Analyze\",\"type\":\"run\",\"reference\":\"my-run\",\"consent\":true}")
				.andExpect(status().isOk()).andExpect(jsonPath("$.sources[0]").value(
						"Run 2026-04-01: my-run (ID my-run)"));
		ArgumentCaptor<String> input = ArgumentCaptor.forClass(String.class);
		verify(gemini).generate(eq("test-key"), input.capture());
		assertTrue(input.getValue().contains("\"avgHr\":150"));
		assertFalse(input.getValue().contains("other-run"));
	}

	@Test
	void limitsRepeatedRequestsAndRejectsInvalidRanges() throws Exception {
		chat("{\"question\":\"Hi\",\"type\":\"general\",\"startDate\":\"2025-01-01\","
				+ "\"endDate\":\"2026-12-31\",\"consent\":true}").andExpect(status().isBadRequest());
		when(runs.storedRuns(athleteId)).thenReturn(List.of());
		chat("{\"question\":\"Hi\",\"consent\":true}").andExpect(status().isOk());
		chat("{\"question\":\"Hi again\",\"consent\":true}").andExpect(status().isTooManyRequests());
	}

	private org.springframework.test.web.servlet.ResultActions chat(String body) throws Exception {
		return mvc.perform(post("/api/engine/ai/chat").cookie(cookie).header("Origin", "http://localhost:5173")
				.contentType(MediaType.APPLICATION_JSON).content(body));
	}

	private static GarminRunResponse run(String id, String time, double distance) {
		return new GarminRunResponse(id, id, time, distance, 1800, 360.0, 150, "running");
	}

	private SavedPlan plan() {
		PlanSchedule schedule = new PlanSchedule(List.of(new PlanSchedule.Week(1, LocalDate.parse("2026-04-01"),
				"build", List.of(
						new PlanSchedule.Session(LocalDate.parse("2026-04-01"), "easy", "Easy workout", "Easy", 5.0, 360),
						new PlanSchedule.Session(LocalDate.parse("2026-04-02"), "easy", "Later workout", "Easy", 5.0, 360)))));
		return new SavedPlan(planId, new Goal("Race", 10, 3600, LocalDate.parse("2026-05-01"), 3),
				new GoalTargets(360, 0, 0, 4), new FitnessProfile(List.of()), schedule,
				new StrategySelection(Map.of()), Instant.parse("2026-03-01T00:00:00Z"), null);
	}
}
