package com.runningcoach.engine.goalfeasibility;

import com.runningcoach.engine.EngineStage;
import com.runningcoach.engine.EngineStrategy;

public interface GoalFeasibilityStrategy extends EngineStrategy {
	@Override
	default EngineStage stage() {
		return EngineStage.GOAL_FEASIBILITY;
	}
}
