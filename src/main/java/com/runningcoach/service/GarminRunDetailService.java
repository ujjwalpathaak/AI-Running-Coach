package com.runningcoach.service;

import java.io.IOException;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import com.runningcoach.model.AthleteSession;
import com.runningcoach.repository.GarminRepository;
import com.runningcoach.service.GarminApiClient.DetailResponse;
import com.runningcoach.service.GarminApiClient.GarminApiException;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Service
public class GarminRunDetailService {
	private static final Logger log = LoggerFactory.getLogger(GarminRunDetailService.class);
	private static final String ACTIVITY = "/activity-service/activity/{id}";
	private final GarminRepository connections;
	private final SecretEncryptionService encryption;
	private final GarminApiClient client;
	private final StringRedisTemplate redis;
	private final JsonMapper json;

	public GarminRunDetailService(GarminRepository connections, SecretEncryptionService encryption,
			GarminApiClient client, StringRedisTemplate redis, JsonMapper json) {
		this.connections = connections;
		this.encryption = encryption;
		this.client = client;
		this.redis = redis;
		this.json = json;
	}

	public Map<String, Object> detail(AthleteSession session, String id, boolean refresh) {
		if (id == null || id.isBlank() || id.length() > 200) {
			throw new InvalidRequestException("Invalid Garmin activity ID.");
		}
		String encrypted = connections.findEncryptedKey(session.athleteId)
				.orElseThrow(() -> new NotConnectedException());
		String apiKey;
		try {
			apiKey = encryption.decrypt(encrypted);
		} catch (IllegalArgumentException | IllegalStateException ex) {
			throw new ConnectionUnavailableException(ex);
		}
		String cacheKey = "garmin-detail:" + session.athleteId + ":"
				+ SecretEncryptionService.hashToken(encrypted) + ":" + SecretEncryptionService.hashToken(id);
		if (!refresh) {
			String cached = readCache(cacheKey);
			if (cached != null) {
				try {
					var run = json.readTree(cached);
					if (run != null && run.isObject()) {
						return Map.of("configured", true, "source", "garmin-personal-api", "cache", "hit",
								"store", "redis", "run", run);
					}
					log.warn("Ignoring invalid cached Garmin detail for athlete {}", session.athleteId);
				} catch (JacksonException ex) {
					log.warn("Ignoring invalid cached Garmin detail for athlete {}", session.athleteId, ex);
				}
			}
		}
		String token = client.requestToken(apiKey);
		DetailResponse activity = client.getDetailJson(token, ACTIVITY, id);
		if (activity.status() == 404) throw new GarminApiException(404, "Garmin activity not found.", null);
		if (activity.status() < 200 || activity.status() >= 300 || activity.body() == null || !activity.body().isObject()) {
			throw new GarminApiException(502, "Garmin activity request failed.", null);
		}
		DetailResponse details;
		DetailResponse workouts;
		FitResult fit;
		try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
			var detailsFuture = CompletableFuture.supplyAsync(
					() -> optional(token, ACTIVITY + "/details?maxChartSize=5000&maxPolylineSize=4000", id), executor);
			var workoutFuture = CompletableFuture.supplyAsync(
					() -> optional(token, ACTIVITY + "/workouts", id), executor);
			var fitFuture = CompletableFuture.supplyAsync(() -> fit(token, id), executor);
			details = detailsFuture.join();
			workouts = workoutFuture.join();
			fit = fitFuture.join();
		}
		Map<String, String> endpoints = new LinkedHashMap<>();
		endpoints.put("activity", "ok");
		endpoints.put("details", status(details));
		endpoints.put("workouts", status(workouts));
		endpoints.put("fitDownload", fit.success() ? "ok" : "error");
		Map<String, Object> run = GarminRunDetailMapper.map(id, activity.body(), details.body(), workouts.body(),
				fit.laps(), endpoints);
		boolean cached = fit.success() && details.status() < 500 && workouts.status() < 500
				&& writeCache(cacheKey, json.writeValueAsString(run));
		return Map.of("configured", true, "source", "garmin-personal-api", "cache", "miss",
				"store", cached ? "redis" : "none", "run", run);
	}

	private DetailResponse optional(String token, String path, String id) {
		try {
			DetailResponse response = client.getDetailJson(token, path, id);
			if (response.status() < 200 || response.status() >= 300) {
				log.warn("Garmin optional activity endpoint returned HTTP {}", response.status());
			}
			return response;
		} catch (GarminApiException ex) {
			log.warn("Garmin optional activity endpoint failed: {}", ex.getMessage());
			return new DetailResponse(502, null);
		}
	}

	private FitResult fit(String token, String id) {
		try {
			return new FitResult(true, FitLapDecoder.decode(client.getFitFile(token, id)));
		} catch (IOException | GarminApiException ex) {
			log.warn("Garmin FIT laps unavailable: {}", ex.getMessage());
			return new FitResult(false, List.of());
		}
	}

	private String readCache(String key) {
		try {
			return redis.opsForValue().get(key);
		} catch (RedisConnectionFailureException ex) {
			log.warn("Garmin detail cache unavailable; fetching from Garmin", ex);
			return null;
		}
	}

	private boolean writeCache(String key, String value) {
		try {
			redis.opsForValue().set(key, value, Duration.ofHours(1));
			return true;
		} catch (RedisConnectionFailureException ex) {
			log.warn("Garmin detail cache unavailable; result was not cached", ex);
			return false;
		}
	}

	private static String status(DetailResponse result) {
		return result.status() >= 200 && result.status() < 300 ? "ok" : result.status() == 404 ? "missing" : "error";
	}
	private record FitResult(boolean success, List<FitLapDecoder.Lap> laps) {}

	public static class NotConnectedException extends RuntimeException {}
	public static class InvalidRequestException extends IllegalArgumentException {
		public InvalidRequestException(String message) { super(message); }
	}
	public static class ConnectionUnavailableException extends RuntimeException {
		ConnectionUnavailableException(Throwable cause) { super(cause); }
	}
}
