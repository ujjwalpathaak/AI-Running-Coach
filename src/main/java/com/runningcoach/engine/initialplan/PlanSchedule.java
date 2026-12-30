package com.runningcoach.engine.initialplan;

import java.time.LocalDate;
import java.util.List;

public record PlanSchedule(List<Week> weeks) {

	public record Week(int number, LocalDate startDate, String focus, List<Session> sessions) {
	}

	public record Session(LocalDate date, String type, String title, String description, Double distanceKm,
			Integer targetPaceSecPerKm) {
	}
}
