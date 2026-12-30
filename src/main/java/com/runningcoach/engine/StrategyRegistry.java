package com.runningcoach.engine;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

@Component
public class StrategyRegistry {
	private final Map<EngineStage, Map<String, EngineStrategy<?, ?>>> strategies = new EnumMap<>(EngineStage.class);

	public StrategyRegistry(List<EngineStrategy<?, ?>> available) {
		for (EngineStage stage : EngineStage.values()) {
			strategies.put(stage, new LinkedHashMap<>());
		}
		for (EngineStrategy<?, ?> strategy : available) {
			if (strategy.id() == null || strategy.id().isBlank() || strategy.name() == null || strategy.name().isBlank()) {
				throw new IllegalStateException("Strategy ID and name are required.");
			}
			if (strategies.get(strategy.stage()).putIfAbsent(strategy.id(), strategy) != null) {
				throw new IllegalStateException("Duplicate strategy ID for " + strategy.stage() + ": " + strategy.id());
			}
		}
		for (EngineStage stage : EngineStage.values()) {
			if (!strategies.get(stage).containsKey("standard")) {
				throw new IllegalStateException("Missing standard strategy for " + stage);
			}
		}
	}

	public List<EngineStrategy<?, ?>> options(EngineStage stage) {
		return new ArrayList<>(strategies.get(stage).values());
	}

	public EngineStrategy<?, ?> require(EngineStage stage, String id) {
		EngineStrategy<?, ?> strategy = strategies.get(stage).get(id);
		if (strategy == null) throw new IllegalArgumentException("Invalid strategy for " + stage);
		return strategy;
	}
}
