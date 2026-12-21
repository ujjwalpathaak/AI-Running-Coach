package com.runningcoach;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.WebApplicationContext;

import com.runningcoach.service.GarminApiClient;
import com.runningcoach.model.AthleteSession;
import com.runningcoach.service.GarminService;
import com.runningcoach.service.AuthService;
import com.runningcoach.service.GoogleIdentityVerifier;
import com.runningcoach.service.GoogleIdentityVerifier.GoogleIdentity;
import com.runningcoach.service.SecretEncryptionService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@EnabledIfEnvironmentVariable(named = "GARMIN_INTEGRATION_TEST", matches = "true")
@SpringBootTest(properties = {
		"GARMIN_KEY_ENCRYPTION_KEY=aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
		"spring.sql.init.mode=never"
})
@Transactional
class GarminConnectionIntegrationTests {
	@Autowired JdbcTemplate jdbc;
	@Autowired StringRedisTemplate redis;
	@Autowired GarminService connections;
	@Autowired AuthService auth;
	@Autowired SecretEncryptionService encryption;
	@Autowired WebApplicationContext context;
	@MockitoBean GarminApiClient client;
	@MockitoBean GoogleIdentityVerifier google;
	private MockMvc mvc;

	@BeforeEach
	void setup() {
		mvc = MockMvcBuilders.webAppContextSetup(context).build();
		jdbc.execute("""
				CREATE TEMP TABLE athletes (
				  id uuid PRIMARY KEY DEFAULT gen_random_uuid(), google_subject text NOT NULL UNIQUE,
				  name text NOT NULL, updated_at timestamptz NOT NULL DEFAULT NOW()
				) ON COMMIT DROP
				""");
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
	void storesEncryptedConnectionAndDeletesExactCacheKeys() throws Exception {
		UUID athleteId = UUID.randomUUID();
		String subject = "test-" + UUID.randomUUID();
		String token = UUID.randomUUID().toString();
		String garminKey = "garmin:" + athleteId + ":";
		String runKey = "garmin:" + athleteId + ":stored-runs";
		String fitnessKey = "fitness-widget:" + sha256(subject);
		jdbc.update("INSERT INTO athletes (id, google_subject, name) VALUES (?, ?, ?)", athleteId, subject, "Runner");
		jdbc.update("INSERT INTO auth_sessions VALUES (?, ?, NOW() + interval '1 day')", sha256(token), athleteId);
		when(client.requestToken("test-key")).thenReturn("test-token");
		try {
			AthleteSession session = auth.authenticate(token).orElseThrow();
			assertFalse(connections.status(session).connected);
			redis.opsForValue().set(garminKey, "cached");
			redis.opsForValue().set(runKey, "cached");
			redis.opsForValue().set(fitnessKey, "cached");
			connections.connect(session, "test-key");
			assertTrue(connections.status(session).connected);
			String encrypted = jdbc.queryForObject(
					"SELECT encrypted_api_key FROM garmin_connections WHERE athlete_id = ?", String.class, athleteId);
			assertEquals("test-key", encryption.decrypt(encrypted));
			assertNull(redis.opsForValue().get(garminKey));
			assertEquals("cached", redis.opsForValue().get(runKey));
			assertNull(redis.opsForValue().get(fitnessKey));
			redis.opsForValue().set(garminKey, "cached");
			redis.opsForValue().set(fitnessKey, "cached");
			assertTrue(connections.disconnect(session));
			assertFalse(connections.status(session).connected);
			assertNull(redis.opsForValue().get(garminKey));
			assertEquals("cached", redis.opsForValue().get(runKey));
			assertNull(redis.opsForValue().get(fitnessKey));
			assertEquals(0, jdbc.queryForObject(
					"SELECT COUNT(*) FROM garmin_connections WHERE athlete_id = ?", Integer.class, athleteId));
		} finally {
			redis.delete(garminKey);
			redis.delete(runKey);
			redis.delete(fitnessKey);
		}
	}

	@Test
	void createsRestoresAndRevokesPostgresSession() throws Exception {
		when(google.verify("credential")).thenReturn(new GoogleIdentity("google-subject", "Runner"));
		MvcResult result = mvc.perform(post("/api/auth/session").header("Origin", "http://localhost:5173")
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"credential\":\"credential\"}"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.authenticated").value(true))
				.andExpect(jsonPath("$.athlete.name").value("Runner"))
				.andReturn();
		String header = result.getResponse().getHeader("Set-Cookie");
		assertTrue(header.startsWith("arc_session="));
		assertTrue(header.contains("HttpOnly"));
		assertTrue(header.contains("Path=/api"));
		assertTrue(header.contains("Max-Age=2592000"));
		assertTrue(header.contains("SameSite=Lax"));
		String token = header.substring("arc_session=".length(), header.indexOf(';'));
		assertTrue(token.matches("[A-Za-z0-9_-]{43}"));
		String storedHash = jdbc.queryForObject("SELECT token_hash FROM auth_sessions", String.class);
		assertEquals(sha256(token), storedHash);
		assertEquals(1, jdbc.queryForObject("""
				SELECT COUNT(*) FROM auth_sessions
				WHERE expires_at > NOW() + interval '29 days' AND expires_at <= NOW() + interval '31 days'
				""", Integer.class));

		Cookie cookie = new Cookie("arc_session", token);
		mvc.perform(get("/api/auth/session").cookie(cookie))
				.andExpect(status().isOk()).andExpect(jsonPath("$.athlete.name").value("Runner"));
		mvc.perform(get("/api/garmin/status").cookie(cookie))
				.andExpect(status().isOk()).andExpect(content().json("{\"connected\":false}", true));
		MvcResult logout = mvc.perform(delete("/api/auth/session").header("Origin", "http://localhost:5173").cookie(cookie))
				.andExpect(status().isOk()).andExpect(content().json("{\"signedOut\":true}", true)).andReturn();
		assertTrue(logout.getResponse().getHeader("Set-Cookie").contains("Max-Age=0"));
		assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM auth_sessions", Integer.class));
		mvc.perform(get("/api/auth/session").cookie(cookie))
				.andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("SESSION_REQUIRED"));
	}

	@Test
	void rejectsAndCleansUpExpiredSessions() throws Exception {
		UUID athleteId = UUID.randomUUID();
		jdbc.update("INSERT INTO athletes (id, google_subject, name) VALUES (?, ?, ?)", athleteId, "existing", "Runner");
		jdbc.update("INSERT INTO auth_sessions VALUES (?, ?, NOW() - interval '1 minute')", sha256("expired"), athleteId);
		assertTrue(auth.authenticate("expired").isEmpty());

		when(google.verify("credential")).thenReturn(new GoogleIdentity("existing", "Updated"));
		AuthService.CreatedSession created = auth.signIn("credential");
		assertEquals(athleteId, created.athlete.athleteId);
		assertEquals("Updated", created.athlete.name);
		assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM auth_sessions", Integer.class));
		assertTrue(auth.authenticate(created.token).isPresent());
	}

	private static String sha256(String value) throws Exception {
		return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
				.digest(value.getBytes(StandardCharsets.UTF_8)));
	}
}
