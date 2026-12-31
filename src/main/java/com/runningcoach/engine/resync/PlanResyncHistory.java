package com.runningcoach.engine.resync;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record PlanResyncHistory(LocalDate weekStart, Instant createdAt, Double plannedDistanceKm,
		Double actualDistanceKm, Integer reductionPercent, List<PlanResyncResult.Change> changes) {
}
