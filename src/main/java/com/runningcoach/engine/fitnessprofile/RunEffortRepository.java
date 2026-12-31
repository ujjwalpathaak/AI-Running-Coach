package com.runningcoach.engine.fitnessprofile;

import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class RunEffortRepository {
	private final JdbcTemplate jdbc;

	public RunEffortRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	public List<RunEffort> list(UUID athleteId) {
		return jdbc.query("SELECT run_id, distance, time_sec, avg_hr FROM engine_run_efforts WHERE athlete_id = ?",
				(row, index) -> new RunEffort(row.getString("run_id"),
						DistanceBucket.valueOf(row.getString("distance")),
						row.getObject("time_sec", Integer.class), row.getObject("avg_hr", Integer.class)),
				athleteId);
	}

	@Transactional
	public void save(UUID athleteId, List<RunEffort> efforts) {
		for (RunEffort effort : efforts) {
			jdbc.update("""
					INSERT INTO engine_run_efforts (athlete_id, run_id, distance, time_sec, avg_hr)
					VALUES (?, ?, ?, ?, ?) ON CONFLICT (athlete_id, run_id, distance) DO NOTHING
					""", athleteId, effort.runId(), effort.bucket().name(), effort.timeSec(), effort.avgHr());
		}
	}
}
