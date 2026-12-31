package com.runningcoach.engine.completion;

import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.runningcoach.engine.SavedPlan;
import com.runningcoach.engine.fitnessprofile.FitnessProfile;
import com.runningcoach.engine.fitnessprofile.FitnessProfile.Distance;
import com.runningcoach.engine.fitnessprofile.FitnessProfile.Statistic;
import com.runningcoach.engine.fitnessprofile.FitnessProfile.Timing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StandardPlanCompletionTests {
	private final StandardPlanCompletion strategy = new StandardPlanCompletion();

	@Test
	void comparesFasterSlowerUnchangedNewAndUnavailableResults() {
		FitnessProfile start = new FitnessProfile(List.of(
				distance("5K", 5, 1500, 1600),
				distance("15K", 15, 6000, null),
				distance("21K", 21.0975, 7200, null)));
		FitnessProfile current = new FitnessProfile(List.of(
				distance("5K", 5, 1450, 1650),
				distance("10K", 10, 3000, null),
				distance("21K", 21.0975, 7200, null)));

		PlanAssessment assessment = strategy.execute(input(start, current));

		assertEquals(List.of(
				new PlanAssessment.Improvement("5K", 5, Statistic.BEST, 1500, 1450),
				new PlanAssessment.Improvement("5K", 5, Statistic.MEDIAN, 1600, 1650),
				new PlanAssessment.Improvement("10K", 10, Statistic.BEST, null, 3000),
				new PlanAssessment.Improvement("15K", 15, Statistic.BEST, 6000, null),
				new PlanAssessment.Improvement("21K", 21.0975, Statistic.BEST, 7200, 7200)),
				assessment.improvements());
		assertTrue(assessment.summary().contains("1 faster, 1 slower, 1 unchanged, 1 newly available, 1 no longer available"));
	}

	@Test
	void explainsWhenThereAreNoComparableTimings() {
		FitnessProfile empty = new FitnessProfile(List.of());
		PlanAssessment assessment = strategy.execute(input(empty, empty));
		assertEquals(List.of(), assessment.improvements());
		assertTrue(assessment.summary().contains("No comparable starting and current results"));
	}

	private static PlanCompletionInput input(FitnessProfile start, FitnessProfile current) {
		SavedPlan plan = new SavedPlan(null, null, null, start, null, null, null, null);
		return new PlanCompletionInput(plan, current, List.of(), LocalDate.of(2026, 1, 1));
	}

	private static Distance distance(String label, double km, Integer best, Integer median) {
		return new Distance(label, km, timing(best), timing(median));
	}

	private static Timing timing(Integer seconds) {
		return seconds == null ? null : new Timing(seconds, 300, 150);
	}
}
