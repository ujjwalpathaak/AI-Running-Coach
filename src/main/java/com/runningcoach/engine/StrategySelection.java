package com.runningcoach.engine;

import java.util.Map;

public record StrategySelection(Map<EngineStage, String> selections) {
	public StrategySelection {
		selections = Map.copyOf(selections);
	}
}
