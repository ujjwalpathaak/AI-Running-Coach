package com.runningcoach.engine.fitnessprofile;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.runningcoach.engine.Run;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class FitnessProfileCalculatorTests {
	@Test
	void findsTheFastest5kInsideALongerRun() {
		// 6 km: a slow first kilometre, then 5 km at 300 s/km.
		List<RunSample> samples = new ArrayList<>();
		samples.add(new RunSample(1000, 420, 120));
		for (int km = 2; km <= 6; km++) samples.add(new RunSample(km * 1000, 420 + (km - 1) * 300, 160));

		List<RunEffort> efforts = FitnessProfileCalculator.efforts(run("a", 6, 1920), samples);

		assertEquals(List.of(new RunEffort("a", DistanceBucket.FIVE_K, 1500, 160)), efforts);
	}

	@Test
	void interpolatesBothWindowBoundariesAndWeightsOnlyHeartRateInsideTheWindow() {
		List<RunSample> samples = List.of(
				new RunSample(1000, 600, 100),
				new RunSample(5500, 1500, 180),
				new RunSample(6000, 2000, 200));
		assertEquals(List.of(new RunEffort("a", DistanceBucket.FIVE_K, 1200, 160)),
				FitnessProfileCalculator.efforts(run("a", 6, 2000), samples));
	}

	@Test
	void countsAWholeRunOfAboutTheDistanceOnly() {
		assertEquals(List.of(new RunEffort("a", DistanceBucket.FIVE_K, 1700, 150)),
				FitnessProfileCalculator.efforts(run("a", 4.95, 1700), List.of()));
		assertEquals(List.of(new RunEffort("b", DistanceBucket.FIVE_K, null, null)),
				FitnessProfileCalculator.efforts(run("b", 8, 2400), List.of()));
		assertEquals(List.of(), FitnessProfileCalculator.efforts(run("c", 4.8, 1500), List.of()));
	}

	@Test
	void takesTheBestAndMedianOfEachDistance() {
		FitnessProfile profile = FitnessProfileCalculator.profile(List.of(
				new RunEffort("a", DistanceBucket.FIVE_K, 1800, 150),
				new RunEffort("b", DistanceBucket.FIVE_K, 1500, 170),
				new RunEffort("c", DistanceBucket.FIVE_K, 1600, null),
				new RunEffort("d", DistanceBucket.FIVE_K, 2000, 140),
				new RunEffort("e", DistanceBucket.FIVE_K, null, null)));

		assertEquals(new FitnessProfile.Distance("5K", 5, new FitnessProfile.Timing(1500, 300, 170),
				new FitnessProfile.Timing(1700, 340, 150)), profile.distances().getFirst());
		assertEquals(5, profile.distances().size());
		assertNull(profile.distances().get(1).best());
		assertNull(profile.distances().get(1).median());
	}

	private static Run run(String id, double distanceKm, int durationSec) {
		return new Run(id, Instant.EPOCH, distanceKm, durationSec, null, 150);
	}
}
