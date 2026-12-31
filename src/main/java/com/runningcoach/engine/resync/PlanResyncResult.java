package com.runningcoach.engine.resync;

import java.time.LocalDate;
import java.util.List;

import com.runningcoach.engine.initialplan.PlanSchedule;

/** The full schedule after the resync and the evidence and changes to record. */
public record PlanResyncResult(PlanSchedule schedule, Double plannedDistanceKm, Double actualDistanceKm,
		Integer reductionPercent, List<Change> changes) {

	public record Change(LocalDate date, Double previousDistanceKm, Double newDistanceKm, String reason) {
	}
}
