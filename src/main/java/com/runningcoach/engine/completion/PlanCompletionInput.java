package com.runningcoach.engine.completion;

import java.time.LocalDate;
import java.util.List;

import com.runningcoach.engine.Run;
import com.runningcoach.engine.SavedPlan;
import com.runningcoach.engine.fitnessprofile.FitnessProfile;

/** The current profile contains nullable timings for distances without usable data. */
public record PlanCompletionInput(SavedPlan plan, FitnessProfile currentProfile, List<Run> runsSincePlanStart,
		LocalDate today) {
}
