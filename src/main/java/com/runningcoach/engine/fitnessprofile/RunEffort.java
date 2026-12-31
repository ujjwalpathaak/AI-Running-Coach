package com.runningcoach.engine.fitnessprofile;

/** The fastest stretch of one distance inside one run. The time is null if it could not be worked out. */
public record RunEffort(String runId, DistanceBucket bucket, Integer timeSec, Integer avgHr) {
}
