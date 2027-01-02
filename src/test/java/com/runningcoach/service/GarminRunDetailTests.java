package com.runningcoach.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.runningcoach.controller.GarminRunDetailController;
import com.runningcoach.interceptor.SessionAuthenticationInterceptor;
import com.runningcoach.model.AthleteSession;
import com.runningcoach.repository.AuthRepository;
import com.runningcoach.repository.GarminRepository;
import com.runningcoach.service.GarminApiClient.DetailResponse;
import com.runningcoach.service.GarminApiClient.GarminApiException;

import tools.jackson.databind.json.JsonMapper;

class GarminRunDetailTests {
	private final UUID athlete = UUID.randomUUID();
	private final AthleteSession session = new AthleteSession(athlete, "subject", "Runner");
	private final JsonMapper json = new JsonMapper();
	private GarminRepository connections;
	private SecretEncryptionService encryption;
	private GarminApiClient client;
	private ValueOperations<String, String> values;
	private GarminRunDetailService service;
	private MockMvc mvc;

	@BeforeEach
	@SuppressWarnings("unchecked")
	void setup() {
		connections = mock(GarminRepository.class);
		encryption = mock(SecretEncryptionService.class);
		client = mock(GarminApiClient.class);
		StringRedisTemplate redis = mock(StringRedisTemplate.class);
		values = mock(ValueOperations.class);
		when(redis.opsForValue()).thenReturn(values);
		service = new GarminRunDetailService(connections, encryption, client, redis, json);
		AuthRepository auth = mock(AuthRepository.class);
		when(auth.findSession(anyString())).thenReturn(Optional.of(session));
		mvc = MockMvcBuilders.standaloneSetup(new GarminRunDetailController(service))
				.addInterceptors(new SessionAuthenticationInterceptor(
						new AuthService(auth, mock(GoogleIdentityVerifier.class)), json)).build();
	}

	@Test
	void requiresSessionAndReportsDisconnected() throws Exception {
		mvc.perform(get("/api/garmin/runs/42")).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/garmin/runs/42").cookie(new Cookie("arc_session", "test")))
				.andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.configured").value(false));
		verify(client, never()).requestToken(anyString());
	}

	@Test
	void mapsDetailsAndFallsBackToMetricSplits() throws Exception {
		when(connections.findEncryptedKey(athlete)).thenReturn(Optional.of("encrypted"));
		when(encryption.decrypt("encrypted")).thenReturn("key");
		when(client.requestToken("key")).thenReturn("token");
		when(client.getDetailJson("token", "/activity-service/activity/{id}", "42"))
				.thenReturn(new DetailResponse(200, json.readTree("""
						{"activityId":42,"activityName":"Morning run","activityTypeDTO":{"typeKey":"running"},
						 "summaryDTO":{"distance":1000,"duration":300,"averageHR":145}}
						""")));
		when(client.getDetailJson("token", "/activity-service/activity/{id}/details?maxChartSize=5000&maxPolylineSize=4000", "42"))
				.thenReturn(new DetailResponse(200, json.readTree("""
						{"metricDescriptors":[{"key":"directHeartRate","metricsIndex":2},
						  {"key":"sumDistance","metricsIndex":0},{"key":"sumDuration","metricsIndex":1}],
						 "activityDetailMetrics":[{"metrics":[0,0,140]},{"metrics":[1000,300,150]}]}
						""")));
		when(client.getDetailJson("token", "/activity-service/activity/{id}/workouts", "42"))
				.thenReturn(new DetailResponse(404, null));
		when(client.getFitFile("token", "42")).thenThrow(new GarminApiException(502, "unavailable", null));
		mvc.perform(get("/api/garmin/runs/42").cookie(new Cookie("arc_session", "test")))
				.andExpect(status().isOk()).andExpect(jsonPath("$.run.name").value("Morning run"))
				.andExpect(jsonPath("$.run.performance.distanceKm").value(1.0))
				.andExpect(jsonPath("$.run.lapsSource").value("metrics"))
				.andExpect(jsonPath("$.run.laps[0].durationSec").value(300))
				.andExpect(jsonPath("$.run.laps[0].avgHr").value(145))
				.andExpect(jsonPath("$.run.series.heartRate[1]").value(150))
				.andExpect(jsonPath("$.run.availableEndpoints.fitDownload").value("error"));
		verify(values, never()).set(anyString(), anyString(), any(java.time.Duration.class));
	}

	@Test
	void cachesAreScopedToAthleteAndConnectionAndRefreshBypassesCache() {
		when(connections.findEncryptedKey(athlete)).thenReturn(Optional.of("encrypted"));
		when(encryption.decrypt("encrypted")).thenReturn("key");
		String key = "garmin-detail:" + athlete + ":" + SecretEncryptionService.hashToken("encrypted")
				+ ":" + SecretEncryptionService.hashToken("42");
		when(values.get(key)).thenReturn("{\"name\":\"Cached\"}");
		Map<String, Object> response = service.detail(session, "42", false);
		assertEquals("hit", response.get("cache"));
		verify(client, never()).requestToken(anyString());
		when(client.requestToken("key")).thenReturn("token");
		when(client.getDetailJson("token", "/activity-service/activity/{id}", "42"))
				.thenReturn(new DetailResponse(404, null));
		assertEquals(404, assertThrows(GarminApiException.class,
				() -> service.detail(session, "42", true)).status());
	}

	@Test
	void serializesOfficialFitLapsInTheApiResponse() throws Exception {
		when(connections.findEncryptedKey(athlete)).thenReturn(Optional.of("encrypted"));
		when(encryption.decrypt("encrypted")).thenReturn("key");
		when(client.requestToken("key")).thenReturn("token");
		when(client.getDetailJson("token", "/activity-service/activity/{id}", "42"))
				.thenReturn(new DetailResponse(200, json.readTree("{\"activityName\":\"Run\"}")));
		when(client.getDetailJson("token", "/activity-service/activity/{id}/details?maxChartSize=5000&maxPolylineSize=4000", "42"))
				.thenReturn(new DetailResponse(404, null));
		when(client.getDetailJson("token", "/activity-service/activity/{id}/workouts", "42"))
				.thenReturn(new DetailResponse(404, null));
		when(client.getFitFile("token", "42")).thenReturn(FitLapDecoderTests.fixture());
		mvc.perform(get("/api/garmin/runs/42").cookie(new Cookie("arc_session", "test")))
				.andExpect(status().isOk()).andExpect(jsonPath("$.run.lapsSource").value("fit"))
				.andExpect(jsonPath("$.run.laps[0].distanceKm").value(1.0))
				.andExpect(jsonPath("$.run.laps[0].durationSec").value(300));
	}

	@Test
	void rejectsMalformedRefreshFlag() throws Exception {
		mvc.perform(get("/api/garmin/runs/42").param("refresh", "maybe")
				.cookie(new Cookie("arc_session", "test"))).andExpect(status().isBadRequest());
	}
}
