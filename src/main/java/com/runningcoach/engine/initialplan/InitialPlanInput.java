package com.runningcoach.engine.initialplan;

import java.time.LocalDate;

import com.runningcoach.engine.fitnessprofile.FitnessProfile;
import com.runningcoach.engine.goalfeasibility.Goal;
import com.runningcoach.engine.goalfeasibility.GoalTargets;

public record InitialPlanInput(Goal goal, GoalTargets targets, FitnessProfile profile, LocalDate today) {
}
