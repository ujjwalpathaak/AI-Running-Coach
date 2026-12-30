package com.runningcoach.engine;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.runningcoach.engine.completion.StandardPlanCompletion;
import com.runningcoach.engine.fitnessprofile.StandardFitnessProfile;
import com.runningcoach.engine.goalfeasibility.StandardGoalFeasibility;
import com.runningcoach.engine.initialplan.AlternativeInitialPlan;
import com.runningcoach.engine.initialplan.StandardInitialPlan;
import com.runningcoach.engine.resync.StandardPlanResync;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class EngineOrchestratorTests {
	@Test
	void resolvesThePlansSnapshotRatherThanLaterChanges() {
		EngineStrategy first = mock(EngineStrategy.class);
		EngineStrategy second = mock(EngineStrategy.class);
		when(first.stage()).thenReturn(EngineStage.INITIAL_PLAN);
		when(first.id()).thenReturn("first");
		when(first.name()).thenReturn("First");
		when(second.stage()).thenReturn(EngineStage.INITIAL_PLAN);
		when(second.id()).thenReturn("second");
		when(second.name()).thenReturn("Second");
		List<EngineStrategy> available = new ArrayList<>(standardStrategies());
		available.add(first);
		available.add(second);
		EngineOrchestrator engine = new EngineOrchestrator(new StrategyRegistry(available));
		Map<EngineStage, String> choices = new EnumMap<>(EngineStage.class);
		choices.put(EngineStage.INITIAL_PLAN, "first");
		StrategySelection plan = new StrategySelection(choices);
		choices.put(EngineStage.INITIAL_PLAN, "second");

		engine.execute(EngineStage.INITIAL_PLAN, plan);
		verify(first).execute();
		verify(second, never()).execute();
		assertThrows(IllegalArgumentException.class, () -> engine.execute(EngineStage.PLAN_RESYNC, plan));
	}

	@Test
	void placeholdersFailExplicitlyAndDuplicateIdsAreRejected() {
		EngineOrchestrator engine = new EngineOrchestrator(new StrategyRegistry(standardStrategies()));
		assertThrows(UnsupportedOperationException.class, () -> engine.execute(EngineStage.INITIAL_PLAN,
				new StrategySelection(Map.of(EngineStage.INITIAL_PLAN, "alternative"))));
		List<EngineStrategy> duplicates = new ArrayList<>(standardStrategies());
		duplicates.add(new StandardInitialPlan());
		assertThrows(IllegalStateException.class, () -> new StrategyRegistry(duplicates));
	}

	private static List<EngineStrategy> standardStrategies() {
		return List.of(new StandardFitnessProfile(), new StandardGoalFeasibility(),
				new StandardInitialPlan(), new AlternativeInitialPlan(), new StandardPlanResync(),
				new StandardPlanCompletion());
	}
}
