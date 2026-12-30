package com.runningcoach.engine.fitnessprofile;

import java.time.LocalDate;
import java.util.List;

import com.runningcoach.engine.Run;

/** All stored runs, newest first. The strategy decides which runs qualify and how many it needs. */
public record FitnessProfileInput(List<Run> runs, LocalDate today) {
}
