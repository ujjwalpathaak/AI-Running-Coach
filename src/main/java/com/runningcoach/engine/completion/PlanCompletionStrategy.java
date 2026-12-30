package com.runningcoach.engine.completion;

import com.runningcoach.engine.EngineStage;
import com.runningcoach.engine.EngineStrategy;

public interface PlanCompletionStrategy extends EngineStrategy {
	@Override
	default EngineStage stage() {
		return EngineStage.PLAN_COMPLETION;
	}
}
