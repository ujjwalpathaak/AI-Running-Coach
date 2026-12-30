package com.runningcoach.engine.resync;

import java.time.LocalDate;
import java.util.List;

import com.runningcoach.engine.initialplan.PlanSchedule;

/** The full schedule after the resync, with a reason for each change. */
public record PlanResyncResult(PlanSchedule schedule, List<Change> changes) {

	public record Change(LocalDate date, String reason) {
	}
}
