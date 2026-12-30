package com.runningcoach.engine.goalfeasibility;

import com.runningcoach.engine.EngineStage;
import com.runningcoach.engine.EngineStrategy;
import com.runningcoach.engine.Outcome;

public interface GoalFeasibilityStrategy extends EngineStrategy<GoalFeasibilityInput, Outcome<GoalTargets>> {
	@Override
	default EngineStage stage() {
		return EngineStage.GOAL_FEASIBILITY;
	}
}
