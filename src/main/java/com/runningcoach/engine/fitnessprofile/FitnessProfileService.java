package com.runningcoach.engine.fitnessprofile;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.runningcoach.engine.Run;
import com.runningcoach.service.GarminRunsService;

/** Builds the fitness profile the same way for every athlete, whatever strategies they use. */
@Service
public class FitnessProfileService {
	private final GarminRunsService garmin;
	private final RunEffortRepository efforts;

	public FitnessProfileService(GarminRunsService garmin, RunEffortRepository efforts) {
		this.garmin = garmin;
		this.efforts = efforts;
	}

	public Result build(UUID athleteId, List<Run> runs) {
		Set<String> calculated = efforts.list(athleteId).stream().map(RunEffort::runId).collect(Collectors.toSet());
		Map<String, Run> pending = runs.stream()
				.filter(run -> DistanceBucket.FIVE_K.fits(run.distanceKm()) && !calculated.contains(run.id()))
				.collect(Collectors.toMap(Run::id, Function.identity()));
		// Each run's details are downloaded once; a run that fails is tried again next time.
		String error = garmin.forEachRunSamples(athleteId, List.copyOf(pending.keySet()),
				(runId, samples) -> efforts.save(athleteId,
						FitnessProfileCalculator.efforts(pending.get(runId), samples)));

		Set<String> current = runs.stream().map(Run::id).collect(Collectors.toSet());
		return new Result(FitnessProfileCalculator.profile(
				efforts.list(athleteId).stream().filter(effort -> current.contains(effort.runId())).toList()), error);
	}

	public record Result(FitnessProfile profile, String error) {}
}
