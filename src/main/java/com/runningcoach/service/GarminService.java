package com.runningcoach.service;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.runningcoach.dto.garmin.GarminStatusResponse;
import com.runningcoach.model.AthleteSession;
import com.runningcoach.repository.GarminRepository;

@Service
public class GarminService {
	private static final DateTimeFormatter TIMESTAMP = new DateTimeFormatterBuilder().appendInstant(3).toFormatter();
	private final GarminRepository repository;
	private final SecretEncryptionService encryption;
	private final GarminApiClient client;
	private final CacheService cache;

	public GarminService(GarminRepository repository,
			SecretEncryptionService encryption, GarminApiClient client, CacheService cache) {
		this.repository = repository;
		this.encryption = encryption;
		this.client = client;
		this.cache = cache;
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
		invalidateCache(session);
		return TIMESTAMP.format(connectedAt.truncatedTo(ChronoUnit.MILLIS));
	}

	@Transactional
	public boolean disconnect(AthleteSession session) {
		boolean removed = repository.deleteConnection(session.athleteId);
		invalidateCache(session);
		return removed;
	}

	public Optional<AthleteSession> authenticate(String token) {
		if (token == null || token.isEmpty()) {
			return Optional.empty();
		}
		return repository.findAthleteForSession(SecretEncryptionService.hashToken(token));
	}

	private void invalidateCache(AthleteSession session) {
		cache.deleteByPrefix("garmin:" + session.athleteId + ":");
		cache.delete("fitness-widget:" + SecretEncryptionService.hashToken(session.googleSubject));
	}

	public static class InvalidKeyException extends IllegalArgumentException {
		public InvalidKeyException(String message) {
			super(message);
		}
	}
}
