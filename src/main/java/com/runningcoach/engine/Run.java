package com.runningcoach.engine;

import java.time.Instant;

public record Run(String id, Instant startTime, double distanceKm, int durationSec, Double avgPaceSecPerKm,
		Integer avgHr) {
}
