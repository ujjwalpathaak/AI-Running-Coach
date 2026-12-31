package com.runningcoach.engine.resync;

import java.time.LocalDate;
import java.util.List;

import com.runningcoach.engine.Run;
import com.runningcoach.engine.SavedPlan;
import com.runningcoach.engine.initialplan.InitialPlanStrategy;

/**
 * @param allStoredRuns all stored running activities available to the plan, newest first
 * @param runsSincePlanStart the athlete's progress so far, newest first
 * @param lastResyncWeek Monday of the previously resynced week, or null on the first resync
 * @param initialPlanStrategy the plan's own initial-plan logic, for strategies that rebuild from it
 */
public record PlanResyncInput(SavedPlan plan, List<Run> allStoredRuns, List<Run> runsSincePlanStart,
		LocalDate lastResyncWeek, LocalDate today, InitialPlanStrategy initialPlanStrategy) {
}
