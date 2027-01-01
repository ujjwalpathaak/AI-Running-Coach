package com.runningcoach.controller;

import static com.runningcoach.interceptor.SessionAuthenticationInterceptor.ATHLETE_SESSION;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.runningcoach.annotation.RequireSession;
import com.runningcoach.engine.EngineOrchestrator;
import com.runningcoach.engine.EngineOrchestrator.PlanRejectedException;
import com.runningcoach.engine.EngineRepository;
import com.runningcoach.engine.SavedPlan;
import com.runningcoach.engine.StrategyNotImplementedException;
import com.runningcoach.engine.goalfeasibility.Goal;
import com.runningcoach.engine.goalfeasibility.GoalAssessment;
import com.runningcoach.engine.initialplan.InitialPlanInputException;
import com.runningcoach.model.AthleteSession;

@RestController
@RequestMapping("/api/engine")
public class TrainingController {
	private static final Logger log = LoggerFactory.getLogger(TrainingController.class);
	private final EngineOrchestrator engine;
	private final EngineRepository repository;

	public TrainingController(EngineOrchestrator engine, EngineRepository repository) {
		this.engine = engine;
		this.repository = repository;
	}

	@RequireSession
	@GetMapping("/fitness-profile")
	public Map<String, Object> profile(@RequestAttribute(ATHLETE_SESSION) AthleteSession session) {
		Map<String, Object> body = new HashMap<>();
		var saved = repository.findSavedProfile(session.athleteId).orElse(null);
		body.put("profile", saved == null ? null : saved.profile());
		body.put("lastSuccessfulRefreshDate", saved == null ? null : saved.lastSuccessfulRefreshDate());
		body.put("refreshDue", saved == null
				|| !LocalDate.now(ZoneOffset.UTC).equals(saved.lastSuccessfulRefreshDate()));
		return body;
	}

	@RequireSession
	@PostMapping("/fitness-profile")
	public EngineOrchestrator.FitnessRefresh refreshProfile(
			@RequestAttribute(ATHLETE_SESSION) AthleteSession session) {
		return engine.refreshFitnessProfile(session);
	}

	@RequireSession
	@PostMapping("/goals/assessment")
	public GoalAssessment assessGoal(@RequestAttribute(ATHLETE_SESSION) AthleteSession session,
			@RequestBody GoalRequest request) {
		return engine.assessGoal(session.athleteId, goal(request));
	}

	@RequireSession
	@PostMapping("/goals")
	public SavedPlan createPlan(@RequestAttribute(ATHLETE_SESSION) AthleteSession session,
			@RequestBody GoalRequest request) {
		return engine.createPlan(session.athleteId, goal(request));
	}

	private static Goal goal(GoalRequest request) {
		if (request.title == null || request.title.isBlank() || request.raceDistanceKm == null
				|| request.targetTimeSec == null || request.raceDate == null || request.runningDaysPerWeek == null) {
			throw new PlanRejectedException("Fill in every goal field.");
		}
		return new Goal(request.title.trim(), request.raceDistanceKm,
				request.targetTimeSec, request.raceDate, request.runningDaysPerWeek);
	}

	@RequireSession
	@PostMapping("/plan/sync")
	public EngineOrchestrator.PlanSync syncPlan(@RequestAttribute(ATHLETE_SESSION) AthleteSession session) {
		return engine.syncPlan(session);
	}

	@RequireSession
	@PostMapping("/plan/end")
	public Map<String, Boolean> endPlan(@RequestAttribute(ATHLETE_SESSION) AthleteSession session) {
		engine.endPlan(session.athleteId);
		return Map.of("ended", true);
	}

	@ExceptionHandler({PlanRejectedException.class, InitialPlanInputException.class})
	ResponseEntity<Map<String, String>> rejected(RuntimeException ex) {
		return ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT).body(Map.of("error", ex.getMessage()));
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	ResponseEntity<Map<String, String>> unreadable(Exception ex) {
		return ResponseEntity.badRequest().body(Map.of("error", "Check the goal details and try again."));
	}

	@ExceptionHandler(StrategyNotImplementedException.class)
	ResponseEntity<Map<String, String>> notImplemented(StrategyNotImplementedException ex) {
		return ResponseEntity.status(HttpStatus.NOT_IMPLEMENTED)
				.body(Map.of("error", "This training step is not available yet."));
	}

	@ExceptionHandler({RedisConnectionFailureException.class, CannotGetJdbcConnectionException.class})
	ResponseEntity<Map<String, String>> unavailable(Exception ex) {
		log.error("Training engine is unavailable", ex);
		return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
				.body(Map.of("error", "Something went wrong. Please try again."));
	}

	public static class GoalRequest {
		public String title;
		public Double raceDistanceKm;
		public Integer targetTimeSec;
		public LocalDate raceDate;
		public Integer runningDaysPerWeek;
	}
}
