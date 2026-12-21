package com.runningcoach;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

import com.runningcoach.service.GarminApiClient;
import com.runningcoach.service.CacheService;
import com.runningcoach.model.AthleteSession;
import com.runningcoach.service.GarminService;
import com.runningcoach.service.SecretEncryptionService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@EnabledIfEnvironmentVariable(named = "GARMIN_INTEGRATION_TEST", matches = "true")
@SpringBootTest(properties = "GARMIN_KEY_ENCRYPTION_KEY=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa")
@Transactional
class GarminConnectionIntegrationTests {
	@Autowired JdbcTemplate jdbc;
	@Autowired StringRedisTemplate redis;
	@Autowired GarminService connections;
	@Autowired SecretEncryptionService encryption;
	@Autowired CacheService cache;
	@MockitoBean GarminApiClient client;

	@BeforeEach
	void setup() {
		jdbc.execute("CREATE TEMP TABLE athletes (id uuid PRIMARY KEY, google_subject text NOT NULL) ON COMMIT DROP");
		jdbc.execute("""
				CREATE TEMP TABLE auth_sessions
				(token_hash char(64) PRIMARY KEY, athlete_id uuid NOT NULL, expires_at timestamptz NOT NULL)
				ON COMMIT DROP
				""");
		jdbc.execute("""
				CREATE TEMP TABLE garmin_connections
				(athlete_id uuid PRIMARY KEY, encrypted_api_key text NOT NULL,
				 connected_at timestamptz NOT NULL DEFAULT NOW(), updated_at timestamptz NOT NULL DEFAULT NOW())
				ON COMMIT DROP
				""");
	}

	@Test
	void storesEncryptedConnectionAndInvalidatesAthleteCache() throws Exception {
		UUID athleteId = UUID.randomUUID();
		String subject = "test-" + UUID.randomUUID();
		String token = UUID.randomUUID().toString();
		String runKey = "garmin:" + athleteId + ":stored-runs";
		String fitnessKey = "fitness-widget:" + sha256(subject);
		jdbc.update("INSERT INTO athletes VALUES (?, ?)", athleteId, subject);
		jdbc.update("INSERT INTO auth_sessions VALUES (?, ?, NOW() + interval '1 day')", sha256(token), athleteId);
		when(client.requestToken("test-key")).thenReturn("test-token");
		try {
			AthleteSession session = connections.authenticate(token).orElseThrow();
			assertFalse(connections.status(session).connected);
			redis.opsForValue().set(runKey, "cached");
			redis.opsForValue().set(fitnessKey, "cached");
			connections.connect(session, "test-key");
			assertTrue(connections.status(session).connected);
			String encrypted = jdbc.queryForObject(
					"SELECT encrypted_api_key FROM garmin_connections WHERE athlete_id = ?", String.class, athleteId);
			assertEquals("test-key", encryption.decrypt(encrypted));
			assertNull(redis.opsForValue().get(runKey));
			assertNull(redis.opsForValue().get(fitnessKey));
			redis.opsForValue().set(runKey, "cached");
			redis.opsForValue().set(fitnessKey, "cached");
			assertTrue(connections.disconnect(session));
			assertFalse(connections.status(session).connected);
			assertNull(redis.opsForValue().get(runKey));
			assertNull(redis.opsForValue().get(fitnessKey));
			assertEquals(0, jdbc.queryForObject(
					"SELECT COUNT(*) FROM garmin_connections WHERE athlete_id = ?", Integer.class, athleteId));
		} finally {
			redis.delete(runKey);
			redis.delete(fitnessKey);
		}
	}

	@Test
	void cacheServiceDeletesOnlyMatchingLiteralPrefixAndExactKey() {
		String base = "test-cache:" + UUID.randomUUID() + ":";
		String prefix = base + "[*]?\\:";
		String matchingKey = prefix + "item";
		String otherKey = base + "other:item";
		try {
			redis.opsForValue().set(matchingKey, "cached");
			redis.opsForValue().set(otherKey, "cached");
			cache.deleteByPrefix(prefix);
			assertNull(redis.opsForValue().get(matchingKey));
			assertEquals("cached", redis.opsForValue().get(otherKey));
			cache.delete(otherKey);
			assertNull(redis.opsForValue().get(otherKey));
			cache.deleteByPrefix(prefix);
			assertThrows(IllegalArgumentException.class, () -> cache.deleteByPrefix(""));
		} finally {
			redis.delete(matchingKey);
			redis.delete(otherKey);
		}
	}

	private static String sha256(String value) throws Exception {
		return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
				.digest(value.getBytes(StandardCharsets.UTF_8)));
	}
}
