package com.runningcoach.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiConsumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.runningcoach.dto.garmin.GarminRunResponse;
import com.runningcoach.dto.garmin.GarminRunsResponse;
import com.runningcoach.engine.fitnessprofile.RunSample;
import com.runningcoach.model.AthleteSession;
import com.runningcoach.repository.GarminRepository;
import com.runningcoach.repository.GarminRunRepository;
import com.runningcoach.service.GarminApiClient.GarminApiException;
import com.runningcoach.service.GarminApiClient.GarminTimestampException;

@Service
public class GarminRunsService {
	private static final Logger log = LoggerFactory.getLogger(GarminRunsService.class);
	private static final String DETAILS_FAILED = "Could not read some Garmin activities. Please try again.";
	private final GarminRepository connections;
	private final GarminRunRepository runs;
	private final SecretEncryptionService encryption;
	private final GarminApiClient client;
	private final CacheService cache;

	public GarminRunsService(GarminRepository connections, GarminRunRepository runs,
			SecretEncryptionService encryption, GarminApiClient client, CacheService cache) {
		this.connections = connections;
		this.runs = runs;
		this.encryption = encryption;
		this.client = client;
		this.cache = cache;
	}

	public GarminRunsResponse list(AthleteSession session, LocalDate startDate, LocalDate endDate, Integer limit) {
		List<GarminRunResponse> stored = supportedRuns(runs.list(session.athleteId));
		Optional<String> encrypted = connections.findEncryptedKey(session.athleteId);
		String syncError = null;
		if (encrypted.isPresent()) {
			String key;
			try {
				key = encryption.decrypt(encrypted.get());
			} catch (IllegalArgumentException | IllegalStateException ex) {
				log.error("Could not read the Garmin connection for athlete {}", session.athleteId, ex);
				return response(true, stored, "Could not sync Garmin activities. Please try again.",
						startDate, endDate, limit);
			}
			try {
				LocalDate today = LocalDate.now(ZoneOffset.UTC);
				LocalDate syncStart = stored.isEmpty() ? today.minusDays(90)
						: Instant.parse(stored.getFirst().startTime).atZone(ZoneOffset.UTC).toLocalDate().minusDays(1);
				List<GarminRunResponse> fetched = client.getRuns(key, syncStart, today);
				runs.save(session.athleteId, fetched);
				if (!fetched.isEmpty()) {
					cache.delete("garmin:" + session.athleteId + ":stored-runs");
				}
				stored = supportedRuns(runs.list(session.athleteId));
			} catch (GarminTimestampException ex) {
				log.warn("Garmin activity sync failed for athlete {}: {}", session.athleteId, ex.getMessage());
				syncError = "Could not sync Garmin activities: an activity has no usable UTC timestamp.";
			} catch (GarminApiException ex) {
				log.warn("Garmin activity sync failed for athlete {}: {}", session.athleteId, ex.getMessage());
				syncError = "Could not sync Garmin activities. Please try again.";
			}
		}
		return response(encrypted.isPresent(), stored, syncError, startDate, endDate, limit);
	}

	public List<GarminRunResponse> storedRuns(UUID athleteId) {
		return supportedRuns(runs.list(athleteId));
	}

	/** Fetches the time series of each run. Returns an error message if any of them could not be fetched. */
	public String forEachRunSamples(UUID athleteId, List<String> runIds, BiConsumer<String, List<RunSample>> action) {
		Optional<String> encrypted = connections.findEncryptedKey(athleteId);
		if (runIds.isEmpty()) return null;
		if (encrypted.isEmpty()) return DETAILS_FAILED;
		String token;
		try {
			token = client.requestToken(encryption.decrypt(encrypted.get()));
		} catch (GarminApiException | IllegalArgumentException | IllegalStateException ex) {
			log.warn("Garmin activity details sync failed for athlete {}: {}", athleteId, ex.getMessage());
			return DETAILS_FAILED;
		}
		String error = null;
		for (String runId : runIds) {
			try {
				action.accept(runId, client.getSamples(token, runId));
			} catch (GarminApiException ex) {
				log.warn("Garmin details for activity {} failed: {}", runId, ex.getMessage());
				error = DETAILS_FAILED;
			}
		}
		return error;
	}

	private static List<GarminRunResponse> supportedRuns(List<GarminRunResponse> runs) {
		return runs.stream().filter(run -> GarminApiClient.isSupportedRunType(run.activityType)).toList();
	}

	private GarminRunsResponse response(boolean configured, List<GarminRunResponse> stored, String syncError,
			LocalDate startDate, LocalDate endDate, Integer limit) {
		List<GarminRunResponse> filtered = stored.stream()
				.filter(run -> startDate == null || !LocalDate.parse(run.startTime.substring(0, 10)).isBefore(startDate))
				.filter(run -> endDate == null || !LocalDate.parse(run.startTime.substring(0, 10)).isAfter(endDate))
				.limit(limit == null ? Long.MAX_VALUE : limit)
				.toList();
		return new GarminRunsResponse(configured, filtered, syncError);
	}
}
