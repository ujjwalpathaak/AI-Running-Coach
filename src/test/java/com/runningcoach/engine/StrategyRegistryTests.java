package com.runningcoach.engine;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.runningcoach.engine.completion.StandardPlanCompletion;
import com.runningcoach.engine.fitnessprofile.StandardFitnessProfile;
import com.runningcoach.engine.goalfeasibility.StandardGoalFeasibility;
import com.runningcoach.engine.initialplan.AlternativeInitialPlan;
import com.runningcoach.engine.initialplan.StandardInitialPlan;
import com.runningcoach.engine.resync.StandardPlanResync;

import static org.junit.jupiter.api.Assertions.assertThrows;

class StrategyRegistryTests {
	@Test
	void placeholdersFailExplicitlyAndDuplicateIdsAreRejected() {
		assertThrows(StrategyNotImplementedException.class, () -> new StandardInitialPlan().execute(null));
		List<EngineStrategy<?, ?>> duplicates = new ArrayList<>(List.of(new StandardFitnessProfile(),
				new StandardGoalFeasibility(), new StandardInitialPlan(), new AlternativeInitialPlan(),
				new StandardPlanResync(), new StandardPlanCompletion()));
		duplicates.add(new StandardInitialPlan());
		assertThrows(IllegalStateException.class, () -> new StrategyRegistry(duplicates));
	}
}
