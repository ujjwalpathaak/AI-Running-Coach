package com.runningcoach.repository;

import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class GarminRepository {
	private final JdbcTemplate jdbc;

	public GarminRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public boolean hasConnection(UUID athleteId) {
		return Objects.requireNonNull(jdbc.queryForObject("""
				SELECT EXISTS (SELECT 1 FROM garmin_connections WHERE athlete_id = ?)
				""", Boolean.class, athleteId), "Connection query returned no result");
	}

	public Optional<String> findEncryptedKey(UUID athleteId) {
		return jdbc.query("SELECT encrypted_api_key FROM garmin_connections WHERE athlete_id = ?",
				(row, index) -> row.getString("encrypted_api_key"), athleteId).stream().findFirst();
	}

	public Instant saveConnection(UUID athleteId, String encryptedApiKey) {
		return jdbc.queryForObject("""
				INSERT INTO garmin_connections (athlete_id, encrypted_api_key)
				VALUES (?, ?)
				ON CONFLICT (athlete_id)
				DO UPDATE SET encrypted_api_key = EXCLUDED.encrypted_api_key,
				              connected_at = NOW(), updated_at = NOW()
				RETURNING connected_at
				""", (row, index) -> row.getTimestamp("connected_at").toInstant(), athleteId, encryptedApiKey);
	}

	public boolean deleteConnection(UUID athleteId) {
		return jdbc.update("DELETE FROM garmin_connections WHERE athlete_id = ?", athleteId) > 0;
	}
}
