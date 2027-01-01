package com.runningcoach.service;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.runningcoach.dto.garmin.GarminStatusResponse;
import com.runningcoach.engine.EngineRepository;
import com.runningcoach.model.AthleteSession;
import com.runningcoach.repository.GarminRepository;

@Service
public class GarminService {
	private static final DateTimeFormatter TIMESTAMP = new DateTimeFormatterBuilder().appendInstant(3).toFormatter();
	private final GarminRepository repository;
	private final SecretEncryptionService encryption;
	private final GarminApiClient client;
	private final CacheService cache;
	private final EngineRepository profiles;

	public GarminService(GarminRepository repository,
			SecretEncryptionService encryption, GarminApiClient client, CacheService cache,
			EngineRepository profiles) {
		this.repository = repository;
		this.encryption = encryption;
		this.client = client;
		this.cache = cache;
		this.profiles = profiles;
	}

	public GarminStatusResponse status(AthleteSession session) {
		UUID athleteId = session.athleteId;
		return new GarminStatusResponse(repository.hasConnection(athleteId));
	}

	@Transactional
	public String connect(AthleteSession session, String apiKey) {
		if (apiKey == null || apiKey.isBlank()) {
			throw new InvalidKeyException("Garmin Personal API key is required.");
		}
		String key = apiKey.trim();
		String encrypted = encryption.encrypt(key);
		client.requestToken(key);
		Instant connectedAt = repository.saveConnection(session.athleteId, encrypted);
		profiles.invalidateProfileRefresh(session.athleteId);
		invalidateCache(session);
		return TIMESTAMP.format(connectedAt.truncatedTo(ChronoUnit.MILLIS));
	}

	@Transactional
	public boolean disconnect(AthleteSession session) {
		boolean removed = repository.deleteConnection(session.athleteId);
		if (removed) profiles.invalidateProfileRefresh(session.athleteId);
		invalidateCache(session);
		return removed;
	}

	private void invalidateCache(AthleteSession session) {
		cache.delete("garmin:" + session.athleteId + ":");
		cache.delete("fitness-widget:" + SecretEncryptionService.hashToken(session.googleSubject));
	}

	public static class InvalidKeyException extends IllegalArgumentException {
		public InvalidKeyException(String message) {
			super(message);
		}
	}
}
