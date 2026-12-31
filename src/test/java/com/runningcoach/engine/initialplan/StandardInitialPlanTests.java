package com.runningcoach.engine.initialplan;

import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.runningcoach.engine.Run;
import com.runningcoach.engine.fitnessprofile.FitnessProfile;
import com.runningcoach.engine.goalfeasibility.Goal;
import com.runningcoach.engine.goalfeasibility.GoalTargets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StandardInitialPlanTests {
	private static final LocalDate START = LocalDate.of(2026, 1, 5);
	private final StandardInitialPlan strategy = new StandardInitialPlan();

	@Test
	void createsBuildDeloadAndTaperWeeksWithCappedMileage() {
		PlanSchedule plan = strategy.execute(input(3, START, START.plusWeeks(6).minusDays(1)));
		assertEquals(List.of("distance", "pace", "deload", "distance", "pace", "taper"),
				plan.weeks().stream().map(PlanSchedule.Week::focus).toList());
		List<Double> volume = plan.weeks().stream().map(StandardInitialPlanTests::volume).toList();
		assertEquals(21, volume.get(0), 0.01);
		assertEquals(volume.get(1) * 0.8, volume.get(2), 0.03);
		assertTrue(volume.get(3) <= volume.get(1) * 1.10 + 0.001);
		assertTrue(volume.get(5) <= volume.get(4) * 0.65 + 0.001);
		assertEquals("Intervals", plan.weeks().get(0).sessions().stream()
				.filter(session -> session.type().equals("quality")).findFirst().orElseThrow().title());
		assertEquals("Tempo", plan.weeks().get(1).sessions().stream()
				.filter(session -> session.type().equals("quality")).findFirst().orElseThrow().title());
		assertTrue(plan.weeks().get(2).sessions().stream().noneMatch(session -> session.type().equals("quality")));
		assertTrue(plan.weeks().getLast().sessions().stream().noneMatch(session -> session.type().equals("quality")));
		assertEquals("rest", plan.weeks().getLast().sessions().getLast().type());
	}

	@Test
	void supportsOneToSevenDaysAndKeepsDatesWithinPlan() {
		for (int days = 1; days <= 7; days++) {
			PlanSchedule plan = strategy.execute(input(days, START, START.plusWeeks(4)));
			assertEquals(days, plan.weeks().getFirst().sessions().stream()
					.filter(session -> !session.type().equals("rest")).count());
			assertTrue(plan.weeks().stream().flatMap(week -> week.sessions().stream())
					.allMatch(session -> !session.date().isBefore(START) && session.date().isBefore(START.plusWeeks(4))));
			assertTrue(volume(plan.weeks().getFirst()) <= 21.00001);
		}
	}

	@Test
	void anAggressiveGoalDoesNotForceMileageBeyondTheBuildCap() {
		InitialPlanInput base = input(3, START, START.plusWeeks(20));
		InitialPlanInput ambitious = new InitialPlanInput(
				new Goal("Race", 42.195, 4200, base.goal().raceDate(), 3),
				new GoalTargets(100, 37.195, 260, 20), base.profile(), base.storedRuns(), START);
		double previousBuild = 21;
		for (PlanSchedule.Week week : strategy.execute(ambitious).weeks()) {
			if (week.focus().equals("deload") || week.focus().equals("taper")) continue;
			double mileage = volume(week);
			assertTrue(mileage <= previousBuild * 1.10 + 0.001);
			previousBuild = Math.max(previousBuild, mileage);
		}
	}

	@Test
	void handlesPartialWeeksAndMovesSingleTaperRunOffRaceEve() {
		PlanSchedule plan = strategy.execute(input(1, START.plusDays(2), START.plusWeeks(2)));
		assertTrue(plan.weeks().getFirst().sessions().stream()
				.allMatch(session -> !session.date().isBefore(START.plusDays(2))));
		assertEquals("rest", plan.weeks().getLast().sessions().getLast().type());
		assertEquals("long", plan.weeks().getLast().sessions().stream()
				.filter(session -> session.date().equals(START.plusWeeks(2).minusDays(2)))
				.findFirst().orElseThrow().type());
	}

	@Test
	void requiresRecentRunsAndDoesNotUseFutureOrStaleActivities() {
		InitialPlanInput base = input(3, START, START.plusWeeks(5));
		InitialPlanInput missing = new InitialPlanInput(base.goal(), base.targets(), base.profile(), List.of(
				run(START.minusDays(28), 5), run(START.plusDays(1), 5)), START);
		assertThrows(InitialPlanInputException.class, () -> strategy.execute(missing));
		PlanSchedule plan = strategy.execute(base);
		assertNotNull(plan.weeks().getFirst().sessions().getFirst().description());
	}

	private static InitialPlanInput input(int days, LocalDate today, LocalDate race) {
		List<Run> runs = new ArrayList<>();
		for (int i = 1; i <= 12; i++) runs.add(run(today.minusDays(i), 7));
		FitnessProfile profile = new FitnessProfile(List.of(
				new FitnessProfile.Distance("5K", 5, new FitnessProfile.Timing(1800, 360, 150), null)));
		return new InitialPlanInput(new Goal("Race", 21.0975, 6600, race, days),
				new GoalTargets(313, 16.0975, 47, 6), profile, runs, today);
	}

	private static Run run(LocalDate date, double distance) {
		return new Run(date.toString(), date.atStartOfDay().toInstant(ZoneOffset.UTC), distance,
				(int) (distance * 360), 360.0, 150);
	}

	private static double volume(PlanSchedule.Week week) {
		return week.sessions().stream().filter(session -> session.distanceKm() != null)
				.mapToDouble(PlanSchedule.Session::distanceKm).sum();
	}
}
