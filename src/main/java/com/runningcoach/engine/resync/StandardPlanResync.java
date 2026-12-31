package com.runningcoach.engine.resync;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import com.runningcoach.engine.Run;
import com.runningcoach.engine.initialplan.PlanSchedule;

@Component
public class StandardPlanResync implements PlanResyncStrategy {
	@Override public String id() { return "standard"; }
	@Override public String name() { return "Weekly Consistency"; }
	@Override public boolean implemented() { return true; }

	@Override
	public PlanResyncResult execute(PlanResyncInput input) {
		if (input == null || input.plan() == null || input.plan().schedule() == null
				|| input.runsSincePlanStart() == null || input.today() == null) {
			throw new IllegalArgumentException("A plan, runs and current date are required for resync.");
		}
		LocalDate monday = input.today().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
		LocalDate previousMonday = monday.minusWeeks(1);
		double planned = input.plan().schedule().weeks().stream()
				.flatMap(week -> week.sessions().stream())
				.filter(session -> !session.date().isBefore(previousMonday) && session.date().isBefore(monday))
				.filter(session -> session.distanceKm() != null)
				.mapToDouble(PlanSchedule.Session::distanceKm).sum();
		double actual = input.runsSincePlanStart().stream()
				.filter(run -> inWeek(run, previousMonday, monday))
				.mapToDouble(Run::distanceKm).sum();
		int reduction = planned <= 0 || actual >= planned * 0.8 ? 0 : actual >= planned * 0.5 ? 20 : 35;
		double factor = 1 - reduction / 100.0;
		List<PlanResyncResult.Change> changes = new ArrayList<>();
		List<PlanSchedule.Week> weeks = new ArrayList<>();
		for (PlanSchedule.Week week : input.plan().schedule().weeks()) {
			List<PlanSchedule.Session> sessions = new ArrayList<>();
			for (PlanSchedule.Session session : week.sessions()) {
				if (reduction == 0 || !session.date().isAfter(input.today()) || session.distanceKm() == null) {
					sessions.add(session);
					continue;
				}
				double adjusted = Math.max(0.01, Math.floor(session.distanceKm() * factor * 100 + 1e-9) / 100);
				if (adjusted == session.distanceKm()) {
					sessions.add(session);
					continue;
				}
				boolean shortQuality = "quality".equals(session.type()) && session.targetPaceSecPerKm() != null
						&& adjusted * session.targetPaceSecPerKm() < 35 * 60;
				sessions.add(shortQuality
						? new PlanSchedule.Session(session.date(), "easy", "Easy run",
								"Conversational effort; slow down or walk as needed.", adjusted, null)
						: new PlanSchedule.Session(session.date(), session.type(), session.title(),
								session.description(), adjusted, session.targetPaceSecPerKm()));
				String reason = "Reduced by " + reduction + "% after the previous week's recorded distance.";
				if (shortQuality) reason += " " + session.title() + " changed to easy because it is too short for quality; target pace removed.";
				changes.add(new PlanResyncResult.Change(session.date(), session.distanceKm(), adjusted,
						reason));
			}
			weeks.add(new PlanSchedule.Week(week.number(), week.startDate(), week.focus(), List.copyOf(sessions)));
		}
		return new PlanResyncResult(new PlanSchedule(List.copyOf(weeks)), planned, actual, reduction,
				List.copyOf(changes));
	}

	private static boolean inWeek(Run run, LocalDate from, LocalDate to) {
		if (run.startTime() == null || !Double.isFinite(run.distanceKm()) || run.distanceKm() <= 0) return false;
		LocalDate date = LocalDate.ofInstant(run.startTime(), ZoneOffset.UTC);
		return !date.isBefore(from) && date.isBefore(to);
	}
}
