package com.runningcoach.engine.goalfeasibility;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.runningcoach.engine.Outcome;
import com.runningcoach.engine.fitnessprofile.FitnessProfile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StandardGoalFeasibilityTests {
	private static final LocalDate TODAY = LocalDate.of(2026, 1, 1);
	private final StandardGoalFeasibility strategy = new StandardGoalFeasibility();
	private final FitnessProfile profile = new FitnessProfile(List.of(
			new FitnessProfile.Distance("5K", 5, new FitnessProfile.Timing(10000, 2000, null), null)));

	@Test
	void ratesGoalsAtTheBenchmarkBoundariesWithoutRejectingAmbitiousGoals() {
		assertEquals(GoalAssessment.Level.ALREADY_MET, assess(5, 10000, 7).value().feasibility().level());
		assertEquals(GoalAssessment.Level.WITHIN_BENCHMARK, assess(5, 9980, 7).value().feasibility().level());
		GoalAssessment ambitious = assess(5, 9979, 7).value();
		assertEquals(GoalAssessment.Level.AMBITIOUS, ambitious.feasibility().level());
		assertEquals(0.21, ambitious.feasibility().requiredWeeklyImprovementPercent(), 0.00001);
		assertFalse(ambitious.feasibility().estimated());
	}

	@Test
	void estimatesOtherDistancesFromTheClosestAvailableBest() {
		FitnessProfile distances = new FitnessProfile(List.of(
				new FitnessProfile.Distance("5K", 5, new FitnessProfile.Timing(1500, 300, 150), null),
				new FitnessProfile.Distance("10K", 10, new FitnessProfile.Timing(3200, 320, 155), null),
				new FitnessProfile.Distance("15K", 15, null, null)));
		GoalAssessment.Feasibility result = strategy.execute(new GoalFeasibilityInput(
				new Goal("Race", 8, 2000, TODAY.plusDays(14), 3), distances, TODAY)).value().feasibility();
		assertEquals("10K", result.baselineLabel());
		assertEquals(3200, result.baselineTimeSec());
		assertEquals((int) Math.round(3200 * Math.pow(0.8, 1.06)), result.estimatedCurrentTimeSec());
		assertTrue(result.estimated());
	}

	@Test
	void validatesInputsAndRequiresAnAvailableBest() {
		assertNotNull(assess(5, 1000, 6).error());
		assertNotNull(assess(0, 1000, 7).error());
		assertNotNull(assess(Double.NaN, 1000, 7).error());
		assertNotNull(assess(5, 0, 7).error());
		assertNotNull(strategy.execute(new GoalFeasibilityInput(
				new Goal("Race", 5, 1000, TODAY.plusDays(7), 8), profile, TODAY)).error());
		assertNotNull(strategy.execute(new GoalFeasibilityInput(
				new Goal("Race", 5, 1000, TODAY.plusDays(7), 3),
				new FitnessProfile(List.of()), TODAY)).error());
	}

	private Outcome<GoalAssessment> assess(double distance, int time, int days) {
		return strategy.execute(new GoalFeasibilityInput(
				new Goal("Race", distance, time, TODAY.plusDays(days), 3), profile, TODAY));
	}
}
