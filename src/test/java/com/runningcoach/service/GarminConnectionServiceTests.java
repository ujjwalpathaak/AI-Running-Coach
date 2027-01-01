package com.runningcoach.service;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.runningcoach.model.AthleteSession;
import com.runningcoach.engine.EngineRepository;
import com.runningcoach.repository.GarminRepository;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GarminConnectionServiceTests {
	private final GarminRepository repository = mock(GarminRepository.class);
	private final SecretEncryptionService encryption = mock(SecretEncryptionService.class);
	private final GarminApiClient client = mock(GarminApiClient.class);
	private final CacheService cache = mock(CacheService.class);
	private final EngineRepository profiles = mock(EngineRepository.class);
	private final UUID athleteId = UUID.randomUUID();
	private final AthleteSession session = new AthleteSession(athleteId, "subject", "Runner");
	private final String garminPrefix = "garmin:" + athleteId + ":";
	private final String fitnessKey = "fitness-widget:" + SecretEncryptionService.hashToken("subject");
	private GarminService service;

	@BeforeEach
	void setup() {
		service = new GarminService(repository, encryption, client, cache, profiles);
	}

	@Test
	void verifiesAndEncryptsBeforeSavingAndInvalidating() {
		when(encryption.encrypt("key")).thenReturn("encrypted");
		when(repository.saveConnection(athleteId, "encrypted")).thenReturn(Instant.parse("2026-01-01T00:00:00Z"));
		assertEquals("2026-01-01T00:00:00.000Z", service.connect(session, " key "));
		var order = inOrder(encryption, client, repository, profiles, cache);
		order.verify(encryption).encrypt("key");
		order.verify(client).requestToken("key");
		order.verify(repository).saveConnection(athleteId, "encrypted");
		order.verify(profiles).invalidateProfileRefresh(athleteId);
		order.verify(cache).delete(garminPrefix);
		order.verify(cache).delete(fitnessKey);
	}

	@Test
	void doesNotStoreRejectedKey() {
		when(encryption.encrypt("key")).thenReturn("encrypted");
		when(client.requestToken("key")).thenThrow(new GarminApiClient.GarminApiException(400, "rejected", null));
		assertThrows(GarminApiClient.GarminApiException.class, () -> service.connect(session, "key"));
		verify(repository, never()).saveConnection(athleteId, "encrypted");
		verify(profiles, never()).invalidateProfileRefresh(athleteId);
		verify(cache, never()).delete(garminPrefix);
		verify(cache, never()).delete(fitnessKey);
	}

	@Test
	void disconnectsAndInvalidates() {
		when(repository.deleteConnection(athleteId)).thenReturn(true);
		assertTrue(service.disconnect(session));
		verify(profiles).invalidateProfileRefresh(athleteId);
		verify(cache).delete(garminPrefix);
		verify(cache).delete(fitnessKey);
	}

	@Test
	void rejectsMissingKey() {
		assertThrows(GarminService.InvalidKeyException.class, () -> service.connect(session, " "));
	}

	@Test
	void acceptsKeyLongerThanPreviousLimit() {
		String key = "a".repeat(4097);
		when(encryption.encrypt(key)).thenReturn("encrypted");
		when(repository.saveConnection(athleteId, "encrypted")).thenReturn(Instant.parse("2026-01-01T00:00:00Z"));
		service.connect(session, key);
		verify(client).requestToken(key);
	}
}
