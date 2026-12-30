package com.runningcoach.engine.completion;

import java.time.LocalDate;
import java.util.List;

import com.runningcoach.engine.Run;
import com.runningcoach.engine.SavedPlan;
import com.runningcoach.engine.fitnessprofile.FitnessProfile;

/** @param currentProfile null when there is not enough data to build one */
public record PlanCompletionInput(SavedPlan plan, FitnessProfile currentProfile, List<Run> runsSincePlanStart,
		LocalDate today) {
}
