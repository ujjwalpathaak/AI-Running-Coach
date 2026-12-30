package com.runningcoach.engine.resync;

import com.runningcoach.engine.EngineStage;
import com.runningcoach.engine.EngineStrategy;

public interface PlanResyncStrategy extends EngineStrategy<PlanResyncInput, PlanResyncResult> {
	@Override
	default EngineStage stage() {
		return EngineStage.PLAN_RESYNC;
	}
}
