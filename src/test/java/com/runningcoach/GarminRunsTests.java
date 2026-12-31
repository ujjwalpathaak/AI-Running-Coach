package com.runningcoach;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.runningcoach.controller.GarminRunsController;
import com.runningcoach.dto.garmin.GarminRunResponse;
import com.runningcoach.interceptor.SessionAuthenticationInterceptor;
import com.runningcoach.model.AthleteSession;
import com.runningcoach.repository.AuthRepository;
import com.runningcoach.repository.GarminRepository;
import com.runningcoach.repository.GarminRunRepository;
import com.runningcoach.service.AuthService;
import com.runningcoach.service.CacheService;
import com.runningcoach.service.GarminApiClient;
import com.runningcoach.service.GarminRunsService;
import com.runningcoach.service.GoogleIdentityVerifier;
import com.runningcoach.service.SecretEncryptionService;
import tools.jackson.databind.json.JsonMapper;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GarminRunsTests {
	private final UUID athlete = UUID.randomUUID();
	private final Cookie cookie = new Cookie("arc_session", "abc");
	private GarminRepository connections;
	private GarminRunRepository runs;
	private GarminApiClient client;
	private SecretEncryptionService encryption;
	private CacheService cache;
	private MockMvc mvc;

	@BeforeEach
	void setup() {
		connections = mock(GarminRepository.class);
		runs = mock(GarminRunRepository.class);
		client = mock(GarminApiClient.class);
		encryption = mock(SecretEncryptionService.class);
		cache = mock(CacheService.class);
		AuthRepository auth = mock(AuthRepository.class);
		when(auth.findSession(anyString())).thenReturn(Optional.of(new AthleteSession(athlete, "subject", "Runner")));
		GarminRunsService service = new GarminRunsService(connections, runs, encryption, client, cache);
		mvc = MockMvcBuilders.standaloneSetup(new GarminRunsController(service))
				.addInterceptors(new SessionAuthenticationInterceptor(
						new AuthService(auth, mock(GoogleIdentityVerifier.class)), new JsonMapper()))
				.build();
	}

	@Test
	void requiresAuthentication() throws Exception {
		mvc.perform(get("/api/garmin/runs")).andExpect(status().isUnauthorized());
		verify(runs, never()).list(any());
	}

	@Test
	void returnsFilteredStoredRunsWhenDisconnected() throws Exception {
		when(connections.findEncryptedKey(athlete)).thenReturn(Optional.empty());
		when(runs.list(athlete)).thenReturn(List.of(run("new", "2026-03-01"), run("middle", "2026-02-01"),
				run("old", "2026-01-01")));
		mvc.perform(get("/api/garmin/runs").cookie(cookie)
				.param("startDate", "2026-01-01").param("endDate", "2026-02-01").param("limit", "1"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.configured").value(false))
				.andExpect(jsonPath("$.source").value("database+garmin-personal-api"))
				.andExpect(jsonPath("$.runs.length()").value(1)).andExpect(jsonPath("$.runs[0].id").value("middle"))
				.andExpect(jsonPath("$.runs[0].distanceKm").value(5));
		verify(client, never()).getRuns(anyString(), any(), any());
	}

	@Test
	void hidesPreviouslyStoredActivitiesOutsideSupportedTypes() throws Exception {
		GarminRunResponse trail = run("trail", "2026-03-01");
		trail.activityType = "trail_running";
		GarminRunResponse treadmill = run("treadmill", "2026-02-01");
		treadmill.activityType = "treadmill_running";
		when(connections.findEncryptedKey(athlete)).thenReturn(Optional.empty());
		when(runs.list(athlete)).thenReturn(List.of(trail, treadmill, run("road", "2026-01-01")));
		mvc.perform(get("/api/garmin/runs").cookie(cookie))
				.andExpect(status().isOk()).andExpect(jsonPath("$.runs.length()").value(2))
				.andExpect(jsonPath("$.runs[0].id").value("treadmill"))
				.andExpect(jsonPath("$.runs[1].id").value("road"));
	}

	@Test
	void ignoredStoredActivitiesDoNotAdvanceTheSyncCursor() throws Exception {
		GarminRunResponse trail = run("trail", "2026-03-01");
		trail.activityType = "trail_running";
		when(connections.findEncryptedKey(athlete)).thenReturn(Optional.of("encrypted"));
		when(encryption.decrypt("encrypted")).thenReturn("key");
		when(runs.list(athlete)).thenReturn(List.of(trail, run("road", "2026-01-01")));
		when(client.getRuns(anyString(), any(), any())).thenReturn(List.of());
		mvc.perform(get("/api/garmin/runs").cookie(cookie)).andExpect(status().isOk())
				.andExpect(jsonPath("$.runs.length()").value(1));
		verify(client).getRuns("key", LocalDate.parse("2025-12-31"), LocalDate.now(java.time.ZoneOffset.UTC));
	}

	@Test
	void returnsStoredRunsAndVisibleWarningWhenSyncFails() throws Exception {
		when(connections.findEncryptedKey(athlete)).thenReturn(Optional.of("encrypted"));
		when(encryption.decrypt("encrypted")).thenReturn("key");
		when(runs.list(athlete)).thenReturn(List.of(run("saved", "2026-02-01")));
		when(client.getRuns(anyString(), any(), any()))
				.thenThrow(new GarminApiClient.GarminApiException(502, "test failure", null));
		mvc.perform(get("/api/garmin/runs").cookie(cookie))
				.andExpect(status().isOk()).andExpect(jsonPath("$.configured").value(true))
				.andExpect(jsonPath("$.runs[0].id").value("saved"))
				.andExpect(jsonPath("$.syncError").value("Could not sync Garmin activities. Please try again."));
		verify(client).getRuns("key", LocalDate.parse("2026-01-31"), LocalDate.now(java.time.ZoneOffset.UTC));
		verify(runs, never()).save(any(), any());
	}

	@Test
	void warnsAboutAmbiguousLocalTimesWithoutSavingPartialSync() throws Exception {
		when(connections.findEncryptedKey(athlete)).thenReturn(Optional.of("encrypted"));
		when(encryption.decrypt("encrypted")).thenReturn("key");
		when(runs.list(athlete)).thenReturn(List.of(run("saved", "2026-02-01")));
		when(client.getRuns(anyString(), any(), any())).thenThrow(new GarminApiClient.GarminTimestampException());
		mvc.perform(get("/api/garmin/runs").cookie(cookie))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.runs[0].id").value("saved"))
				.andExpect(jsonPath("$.syncError").value(
						"Could not sync Garmin activities: an activity has no usable UTC timestamp."));
		verify(runs, never()).save(any(), any());
	}

	@Test
	void initialSyncUsesNinetyDayLookbackAndInvalidatesSharedCaches() throws Exception {
		when(connections.findEncryptedKey(athlete)).thenReturn(Optional.of("encrypted"));
		when(encryption.decrypt("encrypted")).thenReturn("key");
		GarminRunResponse imported = run("new", "2026-02-01");
		when(runs.list(athlete)).thenReturn(List.of(), List.of(imported));
		when(client.getRuns(anyString(), any(), any())).thenReturn(List.of(imported));
		mvc.perform(get("/api/garmin/runs").cookie(cookie)).andExpect(status().isOk())
				.andExpect(jsonPath("$.runs[0].id").value("new"));
		LocalDate today = LocalDate.now(java.time.ZoneOffset.UTC);
		verify(client).getRuns("key", today.minusDays(90), today);
		verify(cache).delete("garmin:" + athlete + ":stored-runs");
	}

	@Test
	void rejectsInvalidFilters() throws Exception {
		mvc.perform(get("/api/garmin/runs").cookie(cookie).param("startDate", "2026-02-30"))
				.andExpect(status().isBadRequest());
		mvc.perform(get("/api/garmin/runs").cookie(cookie).param("startDate", "2026-03-01")
				.param("endDate", "2026-02-01")).andExpect(status().isBadRequest());
		mvc.perform(get("/api/garmin/runs").cookie(cookie).param("limit", "1.5"))
				.andExpect(status().isBadRequest());
	}

	private static GarminRunResponse run(String id, String day) {
		return new GarminRunResponse(id, id, day + "T10:00:00.000Z", 5, 1800, 360.0, 140, "running");
	}
}
