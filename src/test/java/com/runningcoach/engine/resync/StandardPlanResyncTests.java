package com.runningcoach.engine.resync;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.runningcoach.engine.Run;
import com.runningcoach.engine.SavedPlan;
import com.runningcoach.engine.initialplan.PlanSchedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StandardPlanResyncTests {
	private static final LocalDate MONDAY = LocalDate.of(2026, 1, 12);
	private final StandardPlanResync strategy = new StandardPlanResync();

	@Test
	void appliesThresholdsToLastCompletedWeek() {
		assertEquals(0, execute(20, List.of(run("2026-01-05T00:00:00Z", 16))).reductionPercent());
		assertEquals(20, execute(20, List.of(run("2026-01-11T23:59:59Z", 10))).reductionPercent());
		assertEquals(35, execute(20, List.of(run("2026-01-11T23:59:59Z", 9.99))).reductionPercent());
		assertEquals(35, execute(20, List.of(run("2026-01-12T00:00:00Z", 20))).reductionPercent());
		assertEquals(0, execute(0, List.of()).reductionPercent());
	}

	@Test
	void changesOnlyFutureDistancesAndPreservesTaperAndRest() {
		PlanResyncResult result = execute(20, List.of(run("2026-01-07T12:00:00Z", 10)));
		List<PlanSchedule.Week> weeks = result.schedule().weeks();
		assertEquals(20, result.plannedDistanceKm());
		assertEquals(10, result.actualDistanceKm());
		assertEquals(10, weeks.get(1).sessions().get(0).distanceKm());
		assertEquals(8, weeks.get(1).sessions().get(1).distanceKm());
		assertEquals(null, weeks.get(1).sessions().get(2).distanceKm());
		assertEquals(5.2, weeks.get(2).sessions().get(0).distanceKm());
		assertEquals("taper", weeks.get(2).focus());
		assertEquals(2, result.changes().size());
		assertEquals(10, result.changes().getFirst().previousDistanceKm());
		assertEquals(8, result.changes().getFirst().newDistanceKm());
	}

	@Test
	void convertsShortenedQualitySessionToEasy() {
		PlanSchedule schedule = new PlanSchedule(List.of(
				new PlanSchedule.Week(1, MONDAY.minusWeeks(1), "distance",
						List.of(session(MONDAY.minusDays(6), 20.0))),
				new PlanSchedule.Week(2, MONDAY, "pace", List.of(
						new PlanSchedule.Session(MONDAY.plusDays(1), "quality", "Intervals",
								"5 x 3 minutes", 8.0, 285)))));
		SavedPlan plan = new SavedPlan(null, null, null, null, schedule, null, null, null);
		PlanResyncResult result = strategy.execute(new PlanResyncInput(plan, List.of(), List.of(), null, MONDAY, null));
		PlanSchedule.Session adjusted = result.schedule().weeks().get(1).sessions().getFirst();
		assertEquals("easy", adjusted.type());
		assertEquals(null, adjusted.targetPaceSecPerKm());
		assertEquals(5.2, adjusted.distanceKm());
		assertTrue(result.changes().getFirst().reason().contains("Intervals changed to easy"));
	}

	private PlanResyncResult execute(double planned, List<Run> runs) {
		PlanSchedule schedule = new PlanSchedule(List.of(
				new PlanSchedule.Week(1, MONDAY.minusWeeks(1), "distance",
						List.of(session(MONDAY.minusDays(6), planned == 0 ? null : planned))),
				new PlanSchedule.Week(2, MONDAY, "pace", List.of(session(MONDAY, 10.0),
						session(MONDAY.plusDays(1), 10.0), session(MONDAY.plusDays(2), null))),
				new PlanSchedule.Week(3, MONDAY.plusWeeks(1), "taper",
						List.of(session(MONDAY.plusWeeks(1), 6.5)))));
		SavedPlan plan = new SavedPlan(null, null, null, null, schedule, null, null, null);
		return strategy.execute(new PlanResyncInput(plan, runs, runs, null, MONDAY, null));
	}

	private static PlanSchedule.Session session(LocalDate date, Double distance) {
		return new PlanSchedule.Session(date, distance == null ? "rest" : "easy", "Run", "", distance, 300);
	}

	private static Run run(String time, double distance) {
		return new Run("run", Instant.parse(time), distance, 3000, 300.0, null);
	}
}
