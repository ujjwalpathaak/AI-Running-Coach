package com.runningcoach.engine.fitnessprofile;

import java.util.List;

/** The athlete's best and median effort for each distance bucket. */
public record FitnessProfile(List<Distance> distances) {
	/** best and median are null until a run is long enough for the distance. */
	public record Distance(String label, double distanceKm, Timing best, Timing median) {}

	public record Timing(int timeSec, int paceSecPerKm, Integer avgHr) {
		public static Timing of(int timeSec, double distanceKm, Integer avgHr) {
			return new Timing(timeSec, (int) Math.round(timeSec / distanceKm), avgHr);
		}
	}

	public enum Statistic {
		MEDIAN,
		BEST
	}
}
