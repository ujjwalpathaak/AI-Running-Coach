package com.runningcoach.engine.goalfeasibility;

import java.time.temporal.ChronoUnit;
import java.util.Comparator;

import org.springframework.stereotype.Component;

import com.runningcoach.engine.Outcome;
import com.runningcoach.engine.fitnessprofile.FitnessProfile;

@Component
public class StandardGoalFeasibility implements GoalFeasibilityStrategy {
	private static final double BENCHMARK_PERCENT = 0.2;
	private static final double RIEGEL_EXPONENT = 1.06;

	@Override public String id() { return "standard"; }
	@Override public String name() { return "Standard"; }
	@Override public boolean implemented() { return true; }

	@Override
	public Outcome<GoalAssessment> execute(GoalFeasibilityInput input) {
		Goal goal = input.goal();
		if (goal.title() == null || goal.title().isBlank() || !Double.isFinite(goal.raceDistanceKm())
				|| goal.raceDistanceKm() <= 0 || goal.targetTimeSec() <= 0 || goal.raceDate() == null
				|| goal.runningDaysPerWeek() < 1 || goal.runningDaysPerWeek() > 7) {
			return Outcome.rejected("Enter a valid goal, positive distance and time, and 1 to 7 running days per week.");
		}
		long days = ChronoUnit.DAYS.between(input.today(), goal.raceDate());
		if (days < 7) return Outcome.rejected("Race day must be at least 7 days away.");
		if (days > (long) Integer.MAX_VALUE * 7) return Outcome.rejected("Enter a valid race date.");

		FitnessProfile.Distance baseline = input.profile().distances().stream()
				.filter(distance -> distance.best() != null && distance.best().timeSec() > 0
						&& Double.isFinite(distance.distanceKm()) && distance.distanceKm() > 0)
				.min(Comparator.comparingDouble(distance ->
						Math.abs(Math.log(distance.distanceKm()) - Math.log(goal.raceDistanceKm()))))
				.orElse(null);
		if (baseline == null) {
			return Outcome.rejected("Update your fitness profile with a recorded best effort before setting a goal.");
		}
		double currentTime = baseline.best().timeSec()
				* Math.pow(goal.raceDistanceKm() / baseline.distanceKm(), RIEGEL_EXPONENT);
		double goalPace = goal.targetTimeSec() / goal.raceDistanceKm();
		double currentPace = currentTime / goal.raceDistanceKm();
		if (!Double.isFinite(currentTime) || currentTime < 0.5 || currentTime > Integer.MAX_VALUE
				|| !Double.isFinite(goalPace) || goalPace < 0.5 || goalPace > Integer.MAX_VALUE
				|| !Double.isFinite(currentPace) || currentPace > Integer.MAX_VALUE) {
			return Outcome.rejected("Enter a valid distance and goal time.");
		}
		double required = Math.max(0, (1 - goal.targetTimeSec() / currentTime) * 100 / (days / 7.0));
		GoalAssessment.Level level = required == 0 ? GoalAssessment.Level.ALREADY_MET
				: required <= BENCHMARK_PERCENT + 1e-12 ? GoalAssessment.Level.WITHIN_BENCHMARK
				: GoalAssessment.Level.AMBITIOUS;
		GoalTargets targets = new GoalTargets((int) Math.round(goalPace),
				goal.raceDistanceKm() - baseline.distanceKm(), (int) Math.round(currentPace - goalPace),
				(int) Math.ceil(days / 7.0));
		GoalAssessment.Feasibility feasibility = new GoalAssessment.Feasibility(level, required, BENCHMARK_PERCENT,
				(int) Math.round(currentTime), baseline.label(), baseline.distanceKm(), baseline.best().timeSec(),
				Double.compare(goal.raceDistanceKm(), baseline.distanceKm()) != 0);
		return Outcome.accepted(new GoalAssessment(targets, feasibility));
	}
}
