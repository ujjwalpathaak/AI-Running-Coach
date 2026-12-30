package com.runningcoach.engine.fitnessprofile;

import com.runningcoach.engine.EngineStage;
import com.runningcoach.engine.EngineStrategy;

public interface FitnessProfileStrategy extends EngineStrategy {
	@Override
	default EngineStage stage() {
		return EngineStage.FITNESS_PROFILE;
	}
}
