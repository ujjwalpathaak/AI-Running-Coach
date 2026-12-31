package com.runningcoach.engine.fitnessprofile;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import com.runningcoach.engine.Run;

public final class FitnessProfileCalculator {
	private FitnessProfileCalculator() {
	}

	/** One effort for every distance the run is long enough for. */
	public static List<RunEffort> efforts(Run run, List<RunSample> samples) {
		return Arrays.stream(DistanceBucket.values()).filter(bucket -> bucket.fits(run.distanceKm()))
				.map(bucket -> effort(run, bucket, samples)).toList();
	}

	private static RunEffort effort(Run run, DistanceBucket bucket, List<RunSample> recorded) {
		List<RunSample> samples = new ArrayList<>(recorded.size() + 1);
		samples.add(new RunSample(0, 0, null));
		for (RunSample sample : recorded) {
			RunSample previous = samples.getLast();
			if (sample.distanceM() > previous.distanceM() && sample.durationSec() > previous.durationSec()) {
				samples.add(sample);
			}
		}
		double target = bucket.distanceKm * 1000;
		double bestSec = Double.MAX_VALUE;
		double bestStart = 0;
		double bestEnd = 0;
		double lastDistance = samples.getLast().distanceM();
		// A fastest window must start or finish at a sample boundary.
		for (RunSample sample : samples) {
			for (double start : new double[] { sample.distanceM(), sample.distanceM() - target }) {
				if (start < 0 || start + target > lastDistance) continue;
				double startTime = timeAt(samples, start);
				double endTime = timeAt(samples, start + target);
				double seconds = endTime - startTime;
				if (seconds > 0 && seconds < bestSec) {
					bestSec = seconds;
					bestStart = startTime;
					bestEnd = endTime;
				}
			}
		}
		if (bestSec != Double.MAX_VALUE) {
			return new RunEffort(run.id(), bucket, (int) Math.round(bestSec), heartRate(samples, bestStart, bestEnd));
		}
		// No stretch is long enough: a run of about this distance counts as a whole.
		if (run.distanceKm() <= bucket.distanceKm + DistanceBucket.TOLERANCE_KM) {
			return new RunEffort(run.id(), bucket, run.durationSec(), run.avgHr());
		}
		return new RunEffort(run.id(), bucket, null, null);
	}

	private static double timeAt(List<RunSample> samples, double distance) {
		int low = 0;
		int high = samples.size() - 1;
		while (low < high) {
			int middle = (low + high) / 2;
			if (samples.get(middle).distanceM() < distance) low = middle + 1;
			else high = middle;
		}
		RunSample after = samples.get(low);
		if (low == 0 || after.distanceM() == distance) return after.durationSec();
		RunSample before = samples.get(low - 1);
		double fraction = (distance - before.distanceM()) / (after.distanceM() - before.distanceM());
		return before.durationSec() + fraction * (after.durationSec() - before.durationSec());
	}

	private static Integer heartRate(List<RunSample> samples, double start, double end) {
		double total = 0;
		double seconds = 0;
		for (int i = 1; i < samples.size(); i++) {
			Integer heartRate = samples.get(i).heartRate();
			double duration = Math.min(end, samples.get(i).durationSec())
					- Math.max(start, samples.get(i - 1).durationSec());
			if (heartRate == null || duration <= 0) continue;
			total += heartRate * duration;
			seconds += duration;
		}
		return seconds == 0 ? null : (int) Math.round(total / seconds);
	}

	public static FitnessProfile profile(List<RunEffort> efforts) {
		return new FitnessProfile(Arrays.stream(DistanceBucket.values()).map(bucket -> {
			List<RunEffort> timed = efforts.stream()
					.filter(effort -> effort.bucket() == bucket && effort.timeSec() != null)
					.sorted(Comparator.comparing(RunEffort::timeSec)).toList();
			if (timed.isEmpty()) return new FitnessProfile.Distance(bucket.label, bucket.distanceKm, null, null);
			RunEffort best = timed.getFirst();
			return new FitnessProfile.Distance(bucket.label, bucket.distanceKm,
					FitnessProfile.Timing.of(best.timeSec(), bucket.distanceKm, best.avgHr()),
					FitnessProfile.Timing.of(median(timed.stream().map(RunEffort::timeSec).toList()),
							bucket.distanceKm,
							median(timed.stream().map(RunEffort::avgHr).filter(Objects::nonNull).toList())));
		}).toList());
	}

	private static Integer median(List<Integer> values) {
		if (values.isEmpty()) return null;
		List<Integer> sorted = new ArrayList<>(values);
		sorted.sort(null);
		int middle = sorted.size() / 2;
		return sorted.size() % 2 == 1 ? sorted.get(middle)
				: (int) Math.round((sorted.get(middle - 1) + sorted.get(middle)) / 2.0);
	}
}
