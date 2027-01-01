package com.runningcoach.engine;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;

import com.runningcoach.dto.garmin.GarminRunsResponse;
import com.runningcoach.dto.garmin.GarminRunResponse;
import com.runningcoach.engine.completion.CompletionReport;
import com.runningcoach.engine.completion.PlanCompletionInput;
import com.runningcoach.engine.completion.PlanCompletionStrategy;
import com.runningcoach.engine.fitnessprofile.FitnessProfile;
import com.runningcoach.engine.fitnessprofile.FitnessProfileService;
import com.runningcoach.engine.goalfeasibility.Goal;
import com.runningcoach.engine.goalfeasibility.GoalAssessment;
import com.runningcoach.engine.goalfeasibility.GoalFeasibilityInput;
import com.runningcoach.engine.goalfeasibility.GoalFeasibilityStrategy;
import com.runningcoach.engine.goalfeasibility.GoalTargets;
import com.runningcoach.engine.initialplan.InitialPlanInput;
import com.runningcoach.engine.initialplan.InitialPlanStrategy;
import com.runningcoach.engine.initialplan.PlanSchedule;
import com.runningcoach.engine.resync.PlanResyncInput;
import com.runningcoach.engine.resync.PlanResyncHistory;
import com.runningcoach.engine.resync.PlanResyncStrategy;
import com.runningcoach.model.AthleteSession;
import com.runningcoach.service.GarminRunsService;

/** Decides when each stage runs and what it is given and saves. The selected strategies hold the training logic. */
@Service
public class EngineOrchestrator {
	private static final Logger log = LoggerFactory.getLogger(EngineOrchestrator.class);
	private static final String STEP_FAILED = "Something went wrong. Please try again.";

	private final StrategyRegistry registry;
	private final StrategySettingsService settings;
	private final EngineRepository repository;
	private final GarminRunsService garmin;

	private final FitnessProfileService fitness;

	public EngineOrchestrator(StrategyRegistry registry, StrategySettingsService settings,
			EngineRepository repository, GarminRunsService garmin, FitnessProfileService fitness) {
		this.fitness = fitness;
		this.registry = registry;
		this.settings = settings;
		this.repository = repository;
		this.garmin = garmin;
	}

	/** Trigger: once a day from the dashboard, or its update button. */
	public FitnessRefresh refreshFitnessProfile(AthleteSession session) {
		repository.invalidateProfileRefresh(session.athleteId);
		SyncedRuns synced = syncRuns(session);
		FitnessProfileService.Result result = fitness.build(session.athleteId, synced.runs());
		String error = synced.error() != null ? synced.error() : result.error();
		LocalDate refreshedOn = synced.configured() && error == null ? LocalDate.now(ZoneOffset.UTC) : null;
		repository.saveProfile(session.athleteId, result.profile(), refreshedOn);
		return new FitnessRefresh(result.profile(), error);
	}

	/** Assess without creating a plan, so the athlete can review the result first. */
	public GoalAssessment assessGoal(UUID athleteId, Goal goal) {
		FitnessProfile profile = repository.findProfile(athleteId)
				.orElseThrow(() -> new PlanRejectedException("Update your fitness profile before setting a goal."));
		return assess(goal, profile, LocalDate.now(ZoneOffset.UTC), settings.snapshot(athleteId));
	}

	/** Trigger: a new goal. A valid goal goes straight on to the initial plan. */
	public SavedPlan createPlan(UUID athleteId, Goal goal) {
		LocalDate today = LocalDate.now(ZoneOffset.UTC);
		SavedPlan previous = repository.findPlan(athleteId).orElse(null);
		if (previous != null && !previous.goal().raceDate().isBefore(today)) {
			throw new PlanRejectedException("You already have an active plan.");
		}
		FitnessProfile profile = repository.findProfile(athleteId)
				.orElseThrow(() -> new PlanRejectedException("Update your fitness profile before setting a goal."));
		StrategySelection strategies = settings.snapshot(athleteId);

		GoalTargets targets = assess(goal, profile, today, strategies).targets();
		PlanSchedule schedule = strategy(InitialPlanStrategy.class, EngineStage.INITIAL_PLAN, strategies)
				.execute(new InitialPlanInput(goal, targets, profile, mapRuns(garmin.storedRuns(athleteId)), today));

		try {
			repository.createPlan(athleteId, previous == null ? null : previous.id(), goal, targets, profile,
					schedule, strategies);
		} catch (DuplicateKeyException ex) {
			throw new PlanRejectedException("You already have an active plan.");
		}
		return repository.findPlan(athleteId).orElseThrow();
	}

	private GoalAssessment assess(Goal goal, FitnessProfile profile, LocalDate today, StrategySelection strategies) {
		Outcome<GoalAssessment> outcome = strategy(GoalFeasibilityStrategy.class, EngineStage.GOAL_FEASIBILITY, strategies)
				.execute(new GoalFeasibilityInput(goal, profile, today));
		if (outcome.error() != null) throw new PlanRejectedException(outcome.error());
		return outcome.value();
	}

	/** Trigger: dashboard load. Runs the weekly resync and the race-eve assessment when they are due. */
	public PlanSync syncPlan(AthleteSession session) {
		SavedPlan plan = repository.findPlan(session.athleteId).orElse(null);
		if (plan == null) return new PlanSync(null, null, null, List.of());

		LocalDate today = LocalDate.now(ZoneOffset.UTC);
		LocalDate assessmentDay = plan.goal().raceDate().minusDays(1);
		String resyncError = null;
		String completionError = null;
		if (!today.isBefore(assessmentDay)) {
			if (plan.completion() == null) {
				completionError = attempt("assessment", plan, () -> complete(session, plan, today));
			}
		} else if (resyncDue(plan, today)) {
			resyncError = attempt("resync", plan, () -> resync(session, plan, today));
		}
		SavedPlan current = repository.findPlan(session.athleteId).orElse(null);
		return new PlanSync(current, resyncError, completionError,
				current == null ? List.of() : repository.resyncHistory(current.id()));
	}

	public void endPlan(UUID athleteId) {
		repository.endPlan(athleteId);
	}

	// Due on the first load of each week (Monday onwards) after the week the plan was created.
	private boolean resyncDue(SavedPlan plan, LocalDate today) {
		LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
		return startDate(plan).isBefore(monday)
				&& repository.lastResyncWeek(plan.id()).map(monday::isAfter).orElse(true);
	}

	private void resync(AthleteSession session, SavedPlan plan, LocalDate today) {
		List<Run> allRuns = requireSyncedRuns(session).runs();
		List<Run> progress = since(allRuns, plan);
		InitialPlanStrategy initialPlan = strategy(InitialPlanStrategy.class, EngineStage.INITIAL_PLAN,
				plan.strategies());
		LocalDate lastWeek = repository.lastResyncWeek(plan.id()).orElse(null);
		repository.saveResync(plan, today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)), lastWeek,
				strategy(PlanResyncStrategy.class, EngineStage.PLAN_RESYNC, plan.strategies())
						.execute(new PlanResyncInput(plan, allRuns, progress, lastWeek, today, initialPlan)));
	}

	private void complete(AthleteSession session, SavedPlan plan, LocalDate today) {
		SyncedRuns synced = requireSyncedRuns(session);
		Instant raceStart = plan.goal().raceDate().atStartOfDay(ZoneOffset.UTC).toInstant();
		List<Run> beforeRace = synced.runs().stream().filter(run -> run.startTime().isBefore(raceStart)).toList();
		FitnessProfileService.Result result = fitness.build(session.athleteId, beforeRace);
		if (result.error() != null) throw new IllegalStateException(result.error());
		FitnessProfile current = result.profile();
		repository.saveCompletion(plan.id(), new CompletionReport(plan.startingProfile(), current,
				strategy(PlanCompletionStrategy.class, EngineStage.PLAN_COMPLETION, plan.strategies())
						.execute(new PlanCompletionInput(plan, current, since(beforeRace, plan), today))));
	}

	// A failed step must not hide the saved plan. Nothing is recorded, so the next load retries it.
	private String attempt(String step, SavedPlan plan, Runnable action) {
		try {
			action.run();
			return null;
		} catch (StrategyNotImplementedException ex) {
			return "The " + step + " is not available yet.";
		} catch (SyncUnavailableException ex) {
			return ex.getMessage();
		} catch (RuntimeException ex) {
			log.error("Plan {} failed for plan {}", step, plan.id(), ex);
			return STEP_FAILED;
		}
	}

	private SyncedRuns requireSyncedRuns(AthleteSession session) {
		SyncedRuns synced = syncRuns(session);
		if (!synced.configured()) throw new SyncUnavailableException("Connect Garmin to sync your plan.");
		if (synced.error() != null) throw new SyncUnavailableException(synced.error());
		return synced;
	}

	private SyncedRuns syncRuns(AthleteSession session) {
		GarminRunsResponse response = garmin.list(session, null, null, null);
		return new SyncedRuns(mapRuns(response.runs), response.syncError, response.configured);
	}

	private static List<Run> mapRuns(List<GarminRunResponse> runs) {
		return runs.stream()
				.map(run -> new Run(run.id, Instant.parse(run.startTime), run.distanceKm, run.durationSec,
						run.avgPaceSecPerKm, run.avgHr))
				.toList();
	}

	private static List<Run> since(List<Run> runs, SavedPlan plan) {
		Instant start = startDate(plan).atStartOfDay(ZoneOffset.UTC).toInstant();
		return runs.stream().filter(run -> !run.startTime().isBefore(start)).toList();
	}

	private static LocalDate startDate(SavedPlan plan) {
		return LocalDate.ofInstant(plan.createdAt(), ZoneOffset.UTC);
	}

	private <S extends EngineStrategy<?, ?>> S strategy(Class<S> type, EngineStage stage, StrategySelection selection) {
		String id = selection.selections().get(stage);
		if (id == null) throw new IllegalArgumentException("Missing strategy for " + stage);
		return type.cast(registry.require(stage, id));
	}

	private record SyncedRuns(List<Run> runs, String error, boolean configured) {}
	public record FitnessRefresh(FitnessProfile profile, String syncError) {}
	public record PlanSync(SavedPlan plan, String resyncError, String completionError,
			List<PlanResyncHistory> resyncHistory) {}

	private static class SyncUnavailableException extends RuntimeException {
		SyncUnavailableException(String message) { super(message); }
	}

	public static class PlanRejectedException extends RuntimeException {
		public PlanRejectedException(String message) {
			super(message);
		}
	}
}
