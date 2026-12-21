package com.runningcoach.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.runningcoach.model.AthleteSession;

@Repository
public class AuthRepository {
	private final JdbcTemplate jdbc;

	public AuthRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	@Transactional
	public AthleteSession createSession(String subject, String name, String tokenHash, Instant expiresAt) {
		AthleteSession athlete = jdbc.queryForObject("""
				INSERT INTO athletes (google_subject, name) VALUES (?, ?)
				ON CONFLICT (google_subject)
				DO UPDATE SET name = EXCLUDED.name, updated_at = NOW()
				RETURNING id, google_subject, name
				""", (row, index) -> new AthleteSession(row.getObject("id", UUID.class),
						row.getString("google_subject"), row.getString("name")), subject, name);
		jdbc.update("DELETE FROM auth_sessions WHERE expires_at <= NOW()");
		jdbc.update("INSERT INTO auth_sessions (athlete_id, token_hash, expires_at) VALUES (?, ?, ?)",
				athlete.athleteId, tokenHash, Timestamp.from(expiresAt));
		return athlete;
	}

	public Optional<AthleteSession> findSession(String tokenHash) {
		List<AthleteSession> sessions = jdbc.query("""
				SELECT a.id, a.google_subject, a.name
				FROM auth_sessions s JOIN athletes a ON a.id = s.athlete_id
				WHERE s.token_hash = ? AND s.expires_at > NOW()
				""", (row, index) -> new AthleteSession(row.getObject("id", UUID.class),
						row.getString("google_subject"), row.getString("name")), tokenHash);
		return sessions.stream().findFirst();
	}

	public void deleteSession(String tokenHash) {
		jdbc.update("DELETE FROM auth_sessions WHERE token_hash = ?", tokenHash);
	}
}
