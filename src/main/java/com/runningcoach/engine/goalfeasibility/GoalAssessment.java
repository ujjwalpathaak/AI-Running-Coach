package com.runningcoach.engine.goalfeasibility;

public record GoalAssessment(GoalTargets targets, Feasibility feasibility) {
	public record Feasibility(
			Level level,
			double requiredWeeklyImprovementPercent,
			double benchmarkWeeklyImprovementPercent,
			int estimatedCurrentTimeSec,
			String baselineLabel,
			double baselineDistanceKm,
			int baselineTimeSec,
			boolean estimated) {
	}

	public enum Level {
		ALREADY_MET,
		WITHIN_BENCHMARK,
		AMBITIOUS
	}
}
