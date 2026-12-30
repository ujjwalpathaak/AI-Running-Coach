package com.runningcoach.engine;

import org.springframework.stereotype.Service;

@Service
public class EngineOrchestrator {
	private final StrategyRegistry registry;

	public EngineOrchestrator(StrategyRegistry registry) {
		this.registry = registry;
	}

	public void execute(EngineStage stage, StrategySelection planStrategies) {
		String id = planStrategies.selections().get(stage);
		if (id == null) throw new IllegalArgumentException("Missing strategy for " + stage);
		registry.require(stage, id).execute();
	}
}
