package com.runningcoach.engine.fitnessprofile;

import java.util.List;

public record FitnessProfile(int currentPaceSecPerKm, double longestRunKm, double typicalSessionKm,
		List<RaceTiming> raceTimings, List<String> sourceRunIds) {

	public enum Statistic { MEDIAN, BEST }

	public record RaceTiming(String label, double distanceKm, Statistic statistic, int timeSec, int paceSecPerKm,
			Integer avgHr) {
	}
}
