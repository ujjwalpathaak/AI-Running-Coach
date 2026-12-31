package com.runningcoach.engine.initialplan;

import java.time.LocalDate;
import java.util.List;

import com.runningcoach.engine.Run;
import com.runningcoach.engine.fitnessprofile.FitnessProfile;
import com.runningcoach.engine.goalfeasibility.Goal;
import com.runningcoach.engine.goalfeasibility.GoalTargets;

/** Stored runs are supplied without a recency cutoff; each strategy chooses its own calibration window. */
public record InitialPlanInput(Goal goal, GoalTargets targets, FitnessProfile profile, List<Run> storedRuns,
		LocalDate today) {
}
