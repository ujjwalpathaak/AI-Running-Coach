package com.runningcoach.engine;

import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.runningcoach.engine.completion.CompletionReport;
import com.runningcoach.engine.fitnessprofile.DistanceBucket;
import com.runningcoach.engine.fitnessprofile.FitnessProfile;
import com.runningcoach.engine.goalfeasibility.Goal;
import com.runningcoach.engine.goalfeasibility.GoalTargets;
import com.runningcoach.engine.initialplan.PlanSchedule;
import com.runningcoach.engine.resync.PlanResyncResult;
import com.runningcoach.engine.resync.PlanResyncHistory;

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
		return findSavedProfile(athleteId).map(SavedFitnessProfile::profile);
	}

	public Optional<SavedFitnessProfile> findSavedProfile(UUID athleteId) {
		return jdbc.query("SELECT last_successful_refresh_date FROM engine_fitness_profiles WHERE athlete_id = ?",
				(row, index) -> new SavedFitnessProfile(new FitnessProfile(findRaceTimings(athleteId)),
						row.getObject("last_successful_refresh_date", LocalDate.class)),
				athleteId).stream().findFirst();
	}

	public record SavedFitnessProfile(FitnessProfile profile, LocalDate lastSuccessfulRefreshDate) {}

	public void invalidateProfileRefresh(UUID athleteId) {
		jdbc.update("UPDATE engine_fitness_profiles SET last_successful_refresh_date = NULL WHERE athlete_id = ?",
				athleteId);
	}

	private List<FitnessProfile.Distance> findRaceTimings(UUID athleteId) {
		Map<DistanceBucket, FitnessProfile.Distance> distances = new EnumMap<>(DistanceBucket.class);
		jdbc.query("""
				SELECT label, best_time_sec, best_avg_hr, median_time_sec, median_avg_hr
				FROM engine_fitness_race_timings WHERE athlete_id = ?
				""", row -> {
			String label = row.getString("label");
			DistanceBucket bucket = Arrays.stream(DistanceBucket.values())
					.filter(value -> value.label.equals(label)).findFirst().orElseThrow();
			distances.put(bucket, new FitnessProfile.Distance(label, bucket.distanceKm,
					timing(bucket, row.getObject("best_time_sec", Integer.class),
							row.getObject("best_avg_hr", Integer.class)),
					timing(bucket, row.getObject("median_time_sec", Integer.class),
							row.getObject("median_avg_hr", Integer.class))));
		}, athleteId);
		return List.copyOf(distances.values());
	}

	private static FitnessProfile.Timing timing(DistanceBucket bucket, Integer timeSec, Integer avgHr) {
		return timeSec == null ? null : FitnessProfile.Timing.of(timeSec, bucket.distanceKm, avgHr);
	}

	@Transactional
	public void saveProfile(UUID athleteId, FitnessProfile profile, LocalDate lastSuccessfulRefreshDate) {
		// The upsert locks the athlete's row, so concurrent refreshes replace the timings one at a time.
		jdbc.update("""
				INSERT INTO engine_fitness_profiles (athlete_id, last_successful_refresh_date) VALUES (?, ?)
				ON CONFLICT (athlete_id) DO UPDATE SET updated_at = NOW(),
				  last_successful_refresh_date = EXCLUDED.last_successful_refresh_date
				""", athleteId, lastSuccessfulRefreshDate);
		jdbc.update("DELETE FROM engine_fitness_race_timings WHERE athlete_id = ?", athleteId);
		for (FitnessProfile.Distance distance : profile.distances()) {
			FitnessProfile.Timing best = distance.best();
			FitnessProfile.Timing median = distance.median();
			jdbc.update("""
					INSERT INTO engine_fitness_race_timings
					  (athlete_id, label, best_time_sec, best_avg_hr, median_time_sec, median_avg_hr)
					VALUES (?, ?, ?, ?, ?, ?)
					""", athleteId, distance.label(),
					best == null ? null : best.timeSec(), best == null ? null : best.avgHr(),
					median == null ? null : median.timeSec(), median == null ? null : median.avgHr());
		}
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

	public List<PlanResyncHistory> resyncHistory(UUID planId) {
		Map<LocalDate, PlanResyncHistory> history = new LinkedHashMap<>();
		jdbc.query("""
				SELECT r.week_start, r.created_at, r.planned_distance_km, r.actual_distance_km,
				  r.reduction_percent, c.session_date, c.previous_distance_km, c.new_distance_km, c.reason
				FROM engine_plan_resyncs r
				LEFT JOIN engine_plan_resync_changes c ON c.plan_id = r.plan_id AND c.week_start = r.week_start
				WHERE r.plan_id = ? ORDER BY r.week_start DESC, c.position
				""", row -> {
			LocalDate week = row.getObject("week_start", LocalDate.class);
			PlanResyncHistory entry = history.get(week);
			if (entry == null) {
				entry = new PlanResyncHistory(week, row.getTimestamp("created_at").toInstant(),
						row.getObject("planned_distance_km", Double.class),
						row.getObject("actual_distance_km", Double.class),
						row.getObject("reduction_percent", Integer.class), new ArrayList<>());
				history.put(week, entry);
			}
			LocalDate date = row.getObject("session_date", LocalDate.class);
			if (date != null) entry.changes().add(new PlanResyncResult.Change(date,
					row.getObject("previous_distance_km", Double.class),
					row.getObject("new_distance_km", Double.class), row.getString("reason")));
		}, planId);
		return List.copyOf(history.values());
	}

	/** Records the week and applies the new schedule once, even if two page loads resync together. */
	@Transactional
	public void saveResync(SavedPlan plan, LocalDate weekStart, LocalDate previousWeek, PlanResyncResult result) {
		List<UUID> locked = jdbc.queryForList("""
				SELECT id FROM engine_plans WHERE id = ? AND ended_at IS NULL AND completion IS NULL FOR UPDATE
				""", UUID.class, plan.id());
		if (locked.isEmpty()) throw new IllegalStateException("Plan is no longer active.");
		LocalDate latest = lastResyncWeek(plan.id()).orElse(null);
		if (latest != null && !latest.isBefore(weekStart)) return;
		if (!Objects.equals(latest, previousWeek) || !findSchedule(plan.id()).equals(plan.schedule())) {
			throw new IllegalStateException("Plan changed during resync; retry with the latest schedule.");
		}
		int inserted = jdbc.update("""
				INSERT INTO engine_plan_resyncs
				  (plan_id, week_start, planned_distance_km, actual_distance_km, reduction_percent)
				VALUES (?, ?, ?, ?, ?)
				ON CONFLICT (plan_id, week_start) DO NOTHING
				""", plan.id(), Date.valueOf(weekStart), result.plannedDistanceKm(),
				result.actualDistanceKm(), result.reductionPercent());
		if (inserted == 1) {
			jdbc.update("DELETE FROM engine_plan_weeks WHERE plan_id = ?", plan.id());
			insertSchedule(plan.id(), result.schedule());
			int position = 0;
			for (PlanResyncResult.Change change : result.changes()) {
				jdbc.update("""
						INSERT INTO engine_plan_resync_changes
						  (plan_id, week_start, position, session_date, previous_distance_km, new_distance_km, reason)
						VALUES (?, ?, ?, ?, ?, ?, ?)
						""", plan.id(), Date.valueOf(weekStart), position++, change.date(),
						change.previousDistanceKm(), change.newDistanceKm(), change.reason());
			}
		}
	}

	public void saveCompletion(UUID planId, CompletionReport report) {
		jdbc.update("UPDATE engine_plans SET completion = ?::jsonb WHERE id = ? AND completion IS NULL",
				json.writeValueAsString(report), planId);
	}
}
