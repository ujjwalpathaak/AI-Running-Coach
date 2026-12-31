package com.runningcoach.repository;

import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

@Repository
public class GeminiRepository {
	private final JdbcTemplate jdbc;

	public GeminiRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public Optional<String> findKey(UUID athleteId) {
		return jdbc.query("SELECT encrypted_api_key FROM gemini_connections WHERE athlete_id = ?",
				(row, index) -> row.getString("encrypted_api_key"), athleteId).stream().findFirst();
	}

	public void saveKey(UUID athleteId, String encryptedKey) {
		jdbc.update("""
				INSERT INTO gemini_connections (athlete_id, encrypted_api_key) VALUES (?, ?)
				ON CONFLICT (athlete_id) DO UPDATE SET encrypted_api_key = EXCLUDED.encrypted_api_key,
				  connected_at = NOW()
				""", athleteId, encryptedKey);
	}

	public boolean deleteKey(UUID athleteId) {
		return jdbc.update("DELETE FROM gemini_connections WHERE athlete_id = ?", athleteId) > 0;
	}
}
