package com.runningcoach.engine.fitnessprofile;

import com.runningcoach.engine.EngineStage;
import com.runningcoach.engine.EngineStrategy;
import com.runningcoach.engine.Outcome;

public interface FitnessProfileStrategy extends EngineStrategy<FitnessProfileInput, Outcome<FitnessProfile>> {
	@Override
	default EngineStage stage() {
		return EngineStage.FITNESS_PROFILE;
	}
}
