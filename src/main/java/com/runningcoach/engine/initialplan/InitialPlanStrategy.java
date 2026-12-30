package com.runningcoach.engine.initialplan;

import com.runningcoach.engine.EngineStage;
import com.runningcoach.engine.EngineStrategy;

public interface InitialPlanStrategy extends EngineStrategy<InitialPlanInput, PlanSchedule> {
	@Override
	default EngineStage stage() {
		return EngineStage.INITIAL_PLAN;
	}
}
