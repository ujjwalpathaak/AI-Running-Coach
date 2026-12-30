package com.runningcoach.engine;

import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.runningcoach.engine.completion.CompletionReport;
import com.runningcoach.engine.fitnessprofile.FitnessProfile;
import com.runningcoach.engine.goalfeasibility.Goal;
import com.runningcoach.engine.goalfeasibility.GoalTargets;
import com.runningcoach.engine.initialplan.PlanSchedule;
import com.runningcoach.engine.resync.PlanResyncResult;

import tools.jackson.databind.json.JsonMapper;

@Repository
public class EngineRepository {
	private final JdbcTemplate jdbc;
	private final JsonMapper json;

	public EngineRepository(JdbcTemplate jdbc, JsonMapper json) {
		this.jdbc = jdbc;
		this.json = json;
	}

	public Optional<FitnessProfile> findProfile(UUID athleteId) {
		return jdbc.query("""
				SELECT current_pace_sec_per_km, longest_run_km, typical_session_km, source_run_ids
				FROM engine_fitness_profiles WHERE athlete_id = ?
				""", (row, index) -> new FitnessProfile(
				row.getInt("current_pace_sec_per_km"),
				row.getDouble("longest_run_km"),
				row.getDouble("typical_session_km"),
				findRaceTimings(athleteId),
				List.of((String[]) row.getArray("source_run_ids").getArray())),
				athleteId).stream().findFirst();
	}

	private List<FitnessProfile.RaceTiming> findRaceTimings(UUID athleteId) {
		return jdbc.query("""
				SELECT label, distance_km, statistic, time_sec, pace_sec_per_km, avg_hr
				FROM engine_fitness_race_timings WHERE athlete_id = ?
				ORDER BY distance_km, label, statistic DESC
				""", (row, index) -> new FitnessProfile.RaceTiming(
				row.getString("label"),
				row.getDouble("distance_km"),
				FitnessProfile.Statistic.valueOf(row.getString("statistic")),
				row.getInt("time_sec"),
				row.getInt("pace_sec_per_km"),
				row.getObject("avg_hr", Integer.class)),
				athleteId);
	}

	@Transactional
	public void saveProfile(UUID athleteId, FitnessProfile profile) {
		jdbc.update("""
				INSERT INTO engine_fitness_profiles
				  (athlete_id, current_pace_sec_per_km, longest_run_km, typical_session_km, source_run_ids)
				VALUES (?, ?, ?, ?, ?)
				ON CONFLICT (athlete_id) DO UPDATE SET
				  current_pace_sec_per_km = EXCLUDED.current_pace_sec_per_km,
				  longest_run_km = EXCLUDED.longest_run_km,
				  typical_session_km = EXCLUDED.typical_session_km,
				  source_run_ids = EXCLUDED.source_run_ids,
				  updated_at = NOW()
				""", athleteId, profile.currentPaceSecPerKm(), profile.longestRunKm(), profile.typicalSessionKm(),
				profile.sourceRunIds().toArray(String[]::new));
		jdbc.update("DELETE FROM engine_fitness_race_timings WHERE athlete_id = ?", athleteId);
		for (FitnessProfile.RaceTiming timing : profile.raceTimings()) {
			jdbc.update("""
					INSERT INTO engine_fitness_race_timings
					  (athlete_id, label, statistic, distance_km, time_sec, pace_sec_per_km, avg_hr)
					VALUES (?, ?, ?, ?, ?, ?, ?)
					""", athleteId, timing.label(), timing.statistic().name(), timing.distanceKm(), timing.timeSec(),
					timing.paceSecPerKm(), timing.avgHr());
		}
	}

	public void deleteProfile(UUID athleteId) {
		jdbc.update("DELETE FROM engine_fitness_profiles WHERE athlete_id = ?", athleteId);
	}

	/** The latest plan the athlete has not ended, including one whose race day has passed. */
	public Optional<SavedPlan> findPlan(UUID athleteId) {
		return jdbc.query("""
				SELECT id, title, race_distance_km, target_time_sec, race_date, running_days_per_week,
				  target_pace_sec_per_km, distance_gap_km, pace_gap_sec_per_km, weeks_available,
				  starting_profile, strategies, completion, created_at
				FROM engine_plans WHERE athlete_id = ? AND ended_at IS NULL
				""", (row, index) -> new SavedPlan(
				row.getObject("id", UUID.class),
				new Goal(row.getString("title"), row.getDouble("race_distance_km"), row.getInt("target_time_sec"),
						row.getObject("race_date", LocalDate.class), row.getInt("running_days_per_week")),
				new GoalTargets(row.getInt("target_pace_sec_per_km"), row.getDouble("distance_gap_km"),
						row.getInt("pace_gap_sec_per_km"), row.getInt("weeks_available")),
				json.readValue(row.getString("starting_profile"), FitnessProfile.class),
				findSchedule(row.getObject("id", UUID.class)),
				json.readValue(row.getString("strategies"), StrategySelection.class),
				row.getTimestamp("created_at").toInstant(),
				row.getString("completion") == null ? null
						: json.readValue(row.getString("completion"), CompletionReport.class)),
				athleteId).stream().findFirst();
	}

	// One query, so a concurrent resync cannot give weeks and sessions from different schedules.
	private PlanSchedule findSchedule(UUID planId) {
		Map<Integer, PlanSchedule.Week> weeks = new LinkedHashMap<>();
		jdbc.query("""
				SELECT w.week_number, w.start_date, w.focus, s.session_date, s.type, s.title, s.description,
				  s.distance_km, s.target_pace_sec_per_km
				FROM engine_plan_weeks w
				LEFT JOIN engine_plan_sessions s ON s.plan_id = w.plan_id AND s.week_number = w.week_number
				WHERE w.plan_id = ?
				ORDER BY w.week_number, s.position
				""", row -> {
			int number = row.getInt("week_number");
			PlanSchedule.Week week = weeks.get(number);
			if (week == null) {
				week = new PlanSchedule.Week(number, row.getObject("start_date", LocalDate.class),
						row.getString("focus"), new ArrayList<>());
				weeks.put(number, week);
			}
			LocalDate date = row.getObject("session_date", LocalDate.class);
			if (date != null) {
				week.sessions().add(new PlanSchedule.Session(date, row.getString("type"), row.getString("title"),
						row.getString("description"), row.getObject("distance_km", Double.class),
						row.getObject("target_pace_sec_per_km", Integer.class)));
			}
		}, planId);
		return new PlanSchedule(List.copyOf(weeks.values()));
	}

	private void insertSchedule(UUID planId, PlanSchedule schedule) {
		for (PlanSchedule.Week week : schedule.weeks()) {
			jdbc.update("INSERT INTO engine_plan_weeks (plan_id, week_number, start_date, focus) VALUES (?, ?, ?, ?)",
					planId, week.number(), week.startDate(), week.focus());
			int position = 0;
			for (PlanSchedule.Session session : week.sessions()) {
				jdbc.update("""
						INSERT INTO engine_plan_sessions (plan_id, week_number, position, session_date, type, title,
						  description, distance_km, target_pace_sec_per_km)
						VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
						""", planId, week.number(), position++, session.date(), session.type(), session.title(),
						session.description(), session.distanceKm(), session.targetPaceSecPerKm());
			}
		}
	}

	/** Replaces any previous plan. Fails with DuplicateKeyException if another request created one first. */
	@Transactional
	public void createPlan(UUID athleteId, UUID replacedPlanId, Goal goal, GoalTargets targets,
			FitnessProfile profile, PlanSchedule schedule, StrategySelection strategies) {
		if (replacedPlanId != null) jdbc.update("UPDATE engine_plans SET ended_at = NOW() WHERE id = ?", replacedPlanId);
		UUID planId = jdbc.queryForObject("""
				INSERT INTO engine_plans (athlete_id, title, race_distance_km, target_time_sec, race_date,
				  running_days_per_week, target_pace_sec_per_km, distance_gap_km, pace_gap_sec_per_km,
				  weeks_available, starting_profile, strategies)
				VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, ?::jsonb)
				RETURNING id
				""", UUID.class, athleteId, goal.title(), goal.raceDistanceKm(), goal.targetTimeSec(), goal.raceDate(),
				goal.runningDaysPerWeek(), targets.targetPaceSecPerKm(), targets.distanceGapKm(),
				targets.paceGapSecPerKm(), targets.weeksAvailable(), json.writeValueAsString(profile),
				json.writeValueAsString(strategies));
		insertSchedule(planId, schedule);
	}

	public void endPlan(UUID athleteId) {
		jdbc.update("UPDATE engine_plans SET ended_at = NOW() WHERE athlete_id = ? AND ended_at IS NULL", athleteId);
	}

	public Optional<LocalDate> lastResyncWeek(UUID planId) {
		List<Date> weeks = jdbc.queryForList(
				"SELECT MAX(week_start) FROM engine_plan_resyncs WHERE plan_id = ?", Date.class, planId);
		return Optional.ofNullable(weeks.getFirst()).map(Date::toLocalDate);
	}

	/** Records the week and applies the new schedule once, even if two page loads resync together. */
	@Transactional
	public void saveResync(SavedPlan plan, LocalDate weekStart, PlanResyncResult result) {
		int inserted = jdbc.update("""
				INSERT INTO engine_plan_resyncs (plan_id, week_start) VALUES (?, ?)
				ON CONFLICT (plan_id, week_start) DO NOTHING
				""", plan.id(), Date.valueOf(weekStart));
		if (inserted == 1) {
			jdbc.update("DELETE FROM engine_plan_weeks WHERE plan_id = ?", plan.id());
			insertSchedule(plan.id(), result.schedule());
		}
	}

	public void saveCompletion(UUID planId, CompletionReport report) {
		jdbc.update("UPDATE engine_plans SET completion = ?::jsonb WHERE id = ? AND completion IS NULL",
				json.writeValueAsString(report), planId);
	}
}
