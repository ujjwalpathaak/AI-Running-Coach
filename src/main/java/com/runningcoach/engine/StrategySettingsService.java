package com.runningcoach.engine;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Service;

@Service
public class StrategySettingsService {
	private final StrategyRegistry registry;
	private final StrategySettingsRepository repository;

	public StrategySettingsService(StrategyRegistry registry, StrategySettingsRepository repository) {
		this.registry = registry;
		this.repository = repository;
	}

	public Settings get(UUID athleteId) {
		StrategySelection selection = snapshot(athleteId);
		List<Stage> stages = java.util.Arrays.stream(EngineStage.values()).map(stage -> {
			String selected = selection.selections().get(stage);
			List<Option> options = registry.options(stage).stream()
					.map(strategy -> new Option(strategy.id(), strategy.name(), strategy.implemented())).toList();
			return new Stage(stage.name(), stage.label, selected, options);
		}).toList();
		return new Settings(stages);
	}

	public StrategySelection snapshot(UUID athleteId) {
		Map<EngineStage, String> saved = repository.find(athleteId);
		Map<EngineStage, String> selections = new EnumMap<>(EngineStage.class);
		for (EngineStage stage : EngineStage.values()) {
			String id = saved.getOrDefault(stage, "standard");
			registry.require(stage, id);
			selections.put(stage, id);
		}
		return new StrategySelection(selections);
	}

	public void save(UUID athleteId, Map<String, String> requested) {
		if (requested == null || requested.size() != EngineStage.values().length) {
			throw new InvalidSelectionException("Select a strategy for each stage.");
		}
		Map<EngineStage, String> selections = new EnumMap<>(EngineStage.class);
		for (EngineStage stage : EngineStage.values()) {
			String id = requested.get(stage.name());
			if (id == null || id.isBlank()) throw new InvalidSelectionException("Select a strategy for " + stage.label + ".");
			if (registry.options(stage).stream().noneMatch(strategy -> strategy.id().equals(id))) {
				throw new InvalidSelectionException("Invalid strategy for " + stage.label + ".");
			}
			selections.put(stage, id);
		}
		repository.save(athleteId, selections);
	}

	public static class InvalidSelectionException extends IllegalArgumentException {
		public InvalidSelectionException(String message) {
			super(message);
		}
	}

	public record Option(String id, String name, boolean implemented) {}
	public record Stage(String id, String name, String selected, List<Option> options) {}
	public record Settings(List<Stage> stages) {}
}
