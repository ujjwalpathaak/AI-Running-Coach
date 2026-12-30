package com.runningcoach.engine.goalfeasibility;

import java.time.LocalDate;

public record Goal(String title, double raceDistanceKm, int targetTimeSec, LocalDate raceDate,
		int runningDaysPerWeek) {
}
