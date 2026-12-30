package com.runningcoach.engine.goalfeasibility;

import java.time.LocalDate;

import com.runningcoach.engine.fitnessprofile.FitnessProfile;

public record GoalFeasibilityInput(Goal goal, FitnessProfile profile, LocalDate today) {
}
