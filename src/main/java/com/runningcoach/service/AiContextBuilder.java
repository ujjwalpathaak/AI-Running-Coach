package com.runningcoach.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

import com.runningcoach.dto.garmin.GarminRunResponse;
import com.runningcoach.engine.EngineRepository;
import com.runningcoach.engine.SavedPlan;
import com.runningcoach.engine.initialplan.PlanSchedule;
import com.runningcoach.engine.resync.PlanResyncHistory;
import com.runningcoach.service.AiCoachService.ChatRequest;
import com.runningcoach.service.AiCoachService.InvalidRequestException;

@Service
public class AiContextBuilder {
	private static final int RUN_LIMIT = 100;
	private final EngineRepository engine;
	private final GarminRunsService runs;

	public AiContextBuilder(EngineRepository engine, GarminRunsService runs) {
		this.engine = engine;
		this.runs = runs;
	}

	public Context build(UUID athleteId, ChatRequest request) {
		String type = request.type() == null ? "general" : request.type();
		Map<String, Object> data = new LinkedHashMap<>();
		List<String> sources = new ArrayList<>();
		switch (type) {
			case "general" -> general(athleteId, request, data, sources);
			case "workout" -> workout(athleteId, request, data, sources);
			case "resync" -> resync(athleteId, request, data, sources);
			case "run" -> run(athleteId, request, data, sources);
			default -> throw new InvalidRequestException("Unknown AI context type.");
		}
		return new Context(data, List.copyOf(sources));
	}

	private void general(UUID athleteId, ChatRequest request, Map<String, Object> data, List<String> sources) {
		LocalDate today = LocalDate.now(ZoneOffset.UTC);
		LocalDate from = request.startDate() == null ? today.minusDays(27) : request.startDate();
		LocalDate to = request.endDate() == null ? today : request.endDate();
		if ((request.startDate() == null) != (request.endDate() == null) || from.isAfter(to)
				|| ChronoUnit.DAYS.between(from, to) > 365) {
			throw new InvalidRequestException("Choose a valid date range of at most 366 days.");
		}
		List<GarminRunResponse> matching = runs.storedRuns(athleteId).stream()
				.filter(run -> {
					LocalDate date = Instant.parse(run.startTime).atZone(ZoneOffset.UTC).toLocalDate();
					return !date.isBefore(from) && !date.isAfter(to);
				}).toList();
		Map<String, Object> runData = new LinkedHashMap<>();
		runData.put("startDate", from);
		runData.put("endDate", to);
		runData.put("totalRuns", matching.size());
		runData.put("totalDistanceKm", Math.round(matching.stream().mapToDouble(run -> run.distanceKm).sum() * 100.0) / 100.0);
		runData.put("runs", matching.stream().limit(RUN_LIMIT).toList());
		runData.put("truncated", matching.size() > RUN_LIMIT);
		data.put("recordedRuns", runData);
		sources.add("Stored runs from " + from + " to " + to + " (" + matching.size()
				+ (matching.size() > RUN_LIMIT ? "; latest 100 included" : "") + ")");
		matching.stream().limit(RUN_LIMIT).forEach(item -> sources.add(runSource(item)));

		var profile = engine.findProfile(athleteId);
		data.put("fitnessProfile", profile.orElse(null));
		sources.add(profile.isPresent() ? "Saved fitness profile" : "No saved fitness profile");
		var savedPlan = engine.findPlan(athleteId);
		data.put("planAvailable", savedPlan.isPresent());
		if (savedPlan.isEmpty()) sources.add("No open saved plan");
		savedPlan.ifPresent(plan -> {
			data.put("goal", plan.goal());
			data.put("targets", plan.targets());
			LocalDate scheduleFrom = request.startDate() == null ? today : from;
			LocalDate scheduleTo = request.endDate() == null ? today.plusDays(13) : to;
			List<PlanSchedule.Session> sessions = sessions(plan).stream()
					.filter(session -> !session.date().isBefore(scheduleFrom) && !session.date().isAfter(scheduleTo))
					.toList();
			data.put("schedule", sessions.stream().limit(100).toList());
			data.put("scheduleWindow", Map.of("startDate", scheduleFrom, "endDate", scheduleTo,
					"totalSessions", sessions.size(), "truncated", sessions.size() > 100));
			List<PlanResyncHistory> resyncs = engine.resyncHistory(plan.id()).stream().limit(3).toList();
			data.put("recentResyncs", resyncs);
			sources.add("Current goal and plan sessions from " + scheduleFrom + " to " + scheduleTo
					+ " (" + sessions.size() + (sessions.size() > 100 ? "; first 100 included" : "") + ")");
			sessions.stream().limit(100).forEach(session ->
					sources.add("Workout " + session.date() + ": " + session.title()));
			sources.add(resyncs.isEmpty() ? "No saved resyncs" : "Saved resync weeks: "
					+ String.join(", ", resyncs.stream().map(entry -> entry.weekStart().toString()).toList()));
		});
	}

	private void workout(UUID athleteId, ChatRequest request, Map<String, Object> data, List<String> sources) {
		SavedPlan plan = selectedPlan(athleteId, request);
		LocalDate date = parseDate(request.reference());
		List<PlanSchedule.Session> selected = sessions(plan).stream()
				.filter(session -> session.date().equals(date)).toList();
		if (selected.isEmpty()) throw new InvalidRequestException("The selected workout is no longer available.");
		data.put("goal", plan.goal());
		data.put("sessions", selected);
		sources.add("Current goal and saved workout on " + date);
		selected.forEach(session -> sources.add("Workout " + session.date() + ": " + session.title()));
	}

	private void resync(UUID athleteId, ChatRequest request, Map<String, Object> data, List<String> sources) {
		SavedPlan plan = selectedPlan(athleteId, request);
		LocalDate date = parseDate(request.reference());
		PlanResyncHistory selected = engine.resyncHistory(plan.id()).stream()
				.filter(item -> item.weekStart().equals(date)).findFirst()
				.orElseThrow(() -> new InvalidRequestException("The selected resync is no longer available."));
		data.put("resync", selected);
		sources.add("Saved resync for week of " + date);
	}

	private void run(UUID athleteId, ChatRequest request, Map<String, Object> data, List<String> sources) {
		if (request.reference() == null || request.reference().isBlank() || request.reference().length() > 200) {
			throw new InvalidRequestException("Select a stored run.");
		}
		GarminRunResponse selected = runs.storedRuns(athleteId).stream()
				.filter(item -> item.id.equals(request.reference())).findFirst()
				.orElseThrow(() -> new InvalidRequestException("The selected run is no longer available."));
		data.put("run", selected);
		sources.add(runSource(selected));
	}

	private SavedPlan selectedPlan(UUID athleteId, ChatRequest request) {
		SavedPlan plan = engine.findPlan(athleteId)
				.orElseThrow(() -> new InvalidRequestException("The selected plan is no longer available."));
		if (request.planId() == null || !plan.id().toString().equals(request.planId())) {
			throw new InvalidRequestException("The selected plan is no longer available.");
		}
		return plan;
	}

	private static LocalDate parseDate(String value) {
		if (value == null || value.length() != 10) throw new InvalidRequestException("Select a valid date.");
		try {
			return LocalDate.parse(value);
		} catch (java.time.format.DateTimeParseException ex) {
			throw new InvalidRequestException("Select a valid date.");
		}
	}

	private static List<PlanSchedule.Session> sessions(SavedPlan plan) {
		return plan.schedule().weeks().stream().flatMap(week -> week.sessions().stream()).toList();
	}

	private static String runSource(GarminRunResponse run) {
		return "Run " + run.startTime.substring(0, 10) + ": " + run.name + " (ID " + run.id + ")";
	}

	public record Context(Map<String, Object> data, List<String> sources) {}
}
