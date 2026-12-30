package com.runningcoach.engine;

import java.time.Instant;
import java.util.UUID;

import com.runningcoach.engine.completion.CompletionReport;
import com.runningcoach.engine.fitnessprofile.FitnessProfile;
import com.runningcoach.engine.goalfeasibility.Goal;
import com.runningcoach.engine.goalfeasibility.GoalTargets;
import com.runningcoach.engine.initialplan.PlanSchedule;

public record SavedPlan(UUID id, Goal goal, GoalTargets targets, FitnessProfile startingProfile,
		PlanSchedule schedule, StrategySelection strategies, Instant createdAt, CompletionReport completion) {
}
