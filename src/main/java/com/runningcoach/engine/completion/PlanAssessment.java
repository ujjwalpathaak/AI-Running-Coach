package com.runningcoach.engine.completion;

import java.util.List;

import com.runningcoach.engine.fitnessprofile.FitnessProfile.Statistic;

public record PlanAssessment(String summary, List<Improvement> improvements) {

	public record Improvement(String label, double distanceKm, Statistic statistic, Integer startTimeSec,
			Integer currentTimeSec) {
	}
}
