package com.runningcoach.engine.fitnessprofile;

/** One point of a run's time series: distance and timer duration since the start. */
public record RunSample(double distanceM, double durationSec, Integer heartRate) {
}
