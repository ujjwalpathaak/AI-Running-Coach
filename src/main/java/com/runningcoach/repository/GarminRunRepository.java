package com.runningcoach.repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.runningcoach.dto.garmin.GarminRunResponse;

@Repository
public class GarminRunRepository {
	private static final DateTimeFormatter TIMESTAMP = new DateTimeFormatterBuilder().appendInstant(3).toFormatter();
	private final JdbcTemplate jdbc;

	public GarminRunRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public List<GarminRunResponse> list(UUID athleteId) {
		return jdbc.query("""
				SELECT external_activity_id, name, start_time, distance_km, duration_sec,
				       avg_pace_sec_per_km, avg_hr, activity_type
				FROM run_activities WHERE athlete_id = ?
				ORDER BY start_time DESC, external_activity_id DESC
				""", (row, index) -> new GarminRunResponse(
				row.getString("external_activity_id"), row.getString("name"),
				TIMESTAMP.format(row.getTimestamp("start_time").toInstant()),
				row.getDouble("distance_km"), row.getInt("duration_sec"),
				row.getObject("avg_pace_sec_per_km") == null ? null : row.getDouble("avg_pace_sec_per_km"),
				row.getObject("avg_hr") == null ? null : row.getInt("avg_hr"),
				row.getString("activity_type")), athleteId);
	}

	@Transactional
	public void save(UUID athleteId, List<GarminRunResponse> runs) {
		for (GarminRunResponse run : runs) {
			jdbc.update("""
					INSERT INTO run_activities
					(athlete_id, external_activity_id, name, activity_type, start_time,
					 distance_km, duration_sec, avg_pace_sec_per_km, avg_hr)
					VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
					ON CONFLICT (athlete_id, external_activity_id) DO NOTHING
					""", athleteId, run.id, run.name, run.activityType, timestamp(run),
					run.distanceKm, run.durationSec, run.avgPaceSecPerKm, run.avgHr);
		}
	}

	private static Timestamp timestamp(GarminRunResponse run) {
		return Timestamp.from(Instant.parse(run.startTime));
	}
}
