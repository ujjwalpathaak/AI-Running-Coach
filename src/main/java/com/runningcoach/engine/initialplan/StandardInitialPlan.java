package com.runningcoach.engine.initialplan;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.springframework.stereotype.Component;

import com.runningcoach.engine.Run;

@Component
public class StandardInitialPlan implements InitialPlanStrategy {
	private static final double BUILD_FACTOR = 1.10;
	private static final double DELOAD_FACTOR = 0.80;
	private static final double TAPER_FACTOR = 0.65;
	private static final double PACE_BUILD_FACTOR = 0.998;
	private static final int MAX_WEEKS = 520;

	@Override public String id() { return "standard"; }
	@Override public String name() { return "Progressive Distance and Pace"; }
	@Override public boolean implemented() { return true; }

	@Override
	public PlanSchedule execute(InitialPlanInput input) {
		if (input == null || input.goal() == null || input.targets() == null || input.profile() == null
				|| input.profile().distances() == null || input.storedRuns() == null || input.today() == null
				|| input.profile().distances().stream().noneMatch(distance -> distance.best() != null)
				|| input.goal().raceDate() == null || input.goal().runningDaysPerWeek() < 1
				|| input.goal().runningDaysPerWeek() > 7 || input.goal().raceDistanceKm() <= 0
				|| !Double.isFinite(input.goal().raceDistanceKm()) || input.targets().targetPaceSecPerKm() <= 0) {
			throw new InitialPlanInputException("A valid goal, fitness profile and recent runs are required.");
		}
		LocalDate today = input.today();
		LocalDate race = input.goal().raceDate();
		long days = ChronoUnit.DAYS.between(today, race);
		if (days < 7 || days > MAX_WEEKS * 7L - 6) {
			throw new InitialPlanInputException("Race day must be at least 7 days away and within 520 weeks.");
		}
		List<Run> recent = input.storedRuns().stream()
				.filter(run -> run.startTime() != null && run.distanceKm() > 0
						&& Double.isFinite(run.distanceKm()) && run.durationSec() > 0)
				.filter(run -> {
					LocalDate date = LocalDate.ofInstant(run.startTime(), ZoneOffset.UTC);
					return !date.isBefore(today.minusDays(27)) && !date.isAfter(today);
				})
				.sorted(Comparator.comparing(Run::startTime).reversed()).toList();
		if (recent.isEmpty()) {
			throw new InitialPlanInputException("Sync at least one run from the last 28 days before creating a plan.");
		}
		List<Run> calibration = recent.stream().limit(3).toList();
		List<Double> distances = calibration.stream().map(Run::distanceKm).sorted().toList();
		double longest = distances.getLast();
		double typical = median(distances.size() > 1 ? distances.subList(0, distances.size() - 1) : distances);
		double pace = median(calibration.stream().map(run -> run.durationSec() / run.distanceKm()).sorted().toList());
		double weeklyBudget = recent.stream().mapToDouble(Run::distanceKm).sum() / 4;
		if (!Double.isFinite(weeklyBudget) || weeklyBudget < 0.07 || !Double.isFinite(pace)
				|| pace < 1 || pace > Integer.MAX_VALUE / 2.0) {
			throw new InitialPlanInputException("Recent runs do not contain usable distance and pace data.");
		}

		LocalDate firstMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
		LocalDate lastMonday = race.minusDays(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
		int weeks = (int) (ChronoUnit.DAYS.between(firstMonday, lastMonday) / 7) + 1;
		List<ScheduledRun> pattern = schedule(input.goal().runningDaysPerWeek());
		List<PlanSchedule.Week> result = new ArrayList<>();
		double buildLong = longest;
		double buildTypical = typical;
		double buildPace = pace;
		double previousBuildVolume = weeklyBudget;
		int qualityCount = 0;
		for (int index = 0; index < weeks; index++) {
			LocalDate monday = firstMonday.plusWeeks(index);
			boolean needsDistance = input.goal().raceDistanceKm() > buildLong;
			boolean needsPace = input.targets().targetPaceSecPerKm() < buildPace;
			String focus = focus(index, weeks, needsDistance, needsPace);
			if (index > 0 && focus.equals("distance")) {
				buildLong = Math.min(input.goal().raceDistanceKm(), buildLong * BUILD_FACTOR);
				buildTypical *= BUILD_FACTOR;
				weeklyBudget = Math.min(weeklyBudget * BUILD_FACTOR, previousBuildVolume * BUILD_FACTOR);
			} else if (index > 0 && focus.equals("pace")) {
				buildPace = Math.max(input.targets().targetPaceSecPerKm(), buildPace * PACE_BUILD_FACTOR);
			}
			double reduction = focus.equals("deload") ? DELOAD_FACTOR : focus.equals("taper") ? TAPER_FACTOR : 1;
			double planned = 0;
			for (ScheduledRun run : pattern) planned += runDistance(run, buildLong, buildTypical, longest);
			double scale = Math.min(1, weeklyBudget / planned) * reduction;
			if (reduction == 1) {
				double fullWeekVolume = 0;
				for (ScheduledRun run : pattern) {
					fullWeekVolume += Math.floor(runDistance(run, buildLong, buildTypical, longest) * scale * 100) / 100;
				}
				previousBuildVolume = fullWeekVolume;
			}
			List<PlanSchedule.Session> sessions = new ArrayList<>();
			for (int day = 0; day < 7; day++) {
				LocalDate date = monday.plusDays(day);
				if (date.isBefore(today) || !date.isBefore(race)) continue;
				ScheduledRun run = null;
				for (ScheduledRun candidate : pattern) if (candidate.day() == day) run = candidate;
				if (date.equals(race.minusDays(1))) run = null;
				if (run == null) {
					sessions.add(rest(date));
					continue;
				}
				double distance = Math.floor(runDistance(run, buildLong, buildTypical, longest) * scale * 100) / 100;
				if (distance < 0.01) {
					sessions.add(rest(date));
					continue;
				}
				boolean quality = run.type().equals("quality") && reduction == 1
						&& distance * buildPace >= 35 * 60;
				String type = quality ? "quality"
						: run.type().equals("quality") || (focus.equals("taper") && run.secondary())
								? "easy" : run.type();
				String title = type.equals("long") ? "Long run" : type.equals("easy") ? "Easy run"
						: qualityCount++ % 2 == 0 ? "Intervals" : "Tempo";
				String description = switch (title) {
					case "Intervals" -> "Warm up, then 5 x 3 minutes strong with 2 minutes easy; cool down.";
					case "Tempo" -> "Warm up, run a controlled continuous tempo, then cool down.";
					case "Long run" -> "Comfortable aerobic effort; slow down or walk as needed.";
					default -> "Conversational effort; slow down or walk as needed.";
				};
				double multiplier = type.equals("long") ? 1.02 : type.equals("quality") ? 0.95 : 1.10;
				int targetPace = (int) Math.max(1, Math.round(buildPace * multiplier));
				sessions.add(new PlanSchedule.Session(date, type, title, description, distance, targetPace));
			}
			LocalDate fallbackDate = race.minusDays(2);
			if (focus.equals("taper") && sessions.stream().allMatch(session -> session.type().equals("rest"))
					&& !fallbackDate.isBefore(today) && !fallbackDate.isBefore(monday)
					&& fallbackDate.isBefore(monday.plusDays(7))) {
				boolean longRun = input.goal().runningDaysPerWeek() <= 2;
				double fallbackDistance = Math.floor((longRun ? buildLong : buildTypical) * scale * 100) / 100;
				if (fallbackDistance >= 0.01) {
					int position = (int) ChronoUnit.DAYS.between(sessions.getFirst().date(), fallbackDate);
					sessions.set(position, new PlanSchedule.Session(fallbackDate, longRun ? "long" : "easy",
							longRun ? "Long run" : "Easy run",
							"Comfortable effort; slow down or walk as needed.", fallbackDistance,
							(int) Math.max(1, Math.round(buildPace * (longRun ? 1.02 : 1.10)))));
				}
			}
			result.add(new PlanSchedule.Week(index + 1, monday, focus, List.copyOf(sessions)));
		}
		return new PlanSchedule(List.copyOf(result));
	}

	private static String focus(int index, int weeks, boolean needsDistance, boolean needsPace) {
		if (index == weeks - 1) return "taper";
		if ((index + 1) % 3 == 0) return "deload";
		if (needsDistance && needsPace) return index % 3 == 0 ? "distance" : "pace";
		if (needsDistance) return "distance";
		if (needsPace) return "pace";
		return "maintenance";
	}

	private static double runDistance(ScheduledRun run, double longest, double typical, double startingLongest) {
		if (!run.type().equals("long")) return typical;
		return run.secondary() ? Math.min(startingLongest, longest) : longest;
	}

	private static double median(List<Double> sorted) {
		int middle = sorted.size() / 2;
		return sorted.size() % 2 == 1 ? sorted.get(middle) : (sorted.get(middle - 1) + sorted.get(middle)) / 2;
	}

	private static PlanSchedule.Session rest(LocalDate date) {
		return new PlanSchedule.Session(date, "rest", "Rest", "Rest or light mobility.", null, null);
	}

	private static List<ScheduledRun> schedule(int days) {
		return switch (days) {
			case 1 -> List.of(new ScheduledRun(6, "long", false));
			case 2 -> List.of(new ScheduledRun(1, "quality", false), new ScheduledRun(6, "long", false));
			case 3 -> List.of(new ScheduledRun(1, "easy", false), new ScheduledRun(3, "quality", false),
					new ScheduledRun(6, "long", false));
			case 4 -> List.of(new ScheduledRun(1, "long", true), new ScheduledRun(3, "quality", false),
					new ScheduledRun(5, "easy", false), new ScheduledRun(6, "long", false));
			default -> {
				List<ScheduledRun> runs = new ArrayList<>(List.of(new ScheduledRun(0, "long", true),
						new ScheduledRun(1, "easy", false), new ScheduledRun(3, "quality", false),
						new ScheduledRun(5, "easy", false), new ScheduledRun(6, "long", false)));
				if (days >= 6) runs.add(new ScheduledRun(2, "easy", false));
				if (days == 7) runs.add(new ScheduledRun(4, "easy", false));
				yield runs;
			}
		};
	}

	private record ScheduledRun(int day, String type, boolean secondary) {}
}
