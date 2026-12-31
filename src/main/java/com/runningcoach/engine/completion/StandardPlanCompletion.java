package com.runningcoach.engine.completion;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import com.runningcoach.engine.fitnessprofile.DistanceBucket;
import com.runningcoach.engine.fitnessprofile.FitnessProfile;
import com.runningcoach.engine.fitnessprofile.FitnessProfile.Statistic;

@Component
public class StandardPlanCompletion implements PlanCompletionStrategy {
	@Override public String id() { return "standard"; }
	@Override public String name() { return "Fitness Comparison"; }
	@Override public boolean implemented() { return true; }

	@Override
	public PlanAssessment execute(PlanCompletionInput input) {
		if (input == null || input.plan() == null || input.plan().startingProfile() == null
				|| input.currentProfile() == null) {
			throw new IllegalArgumentException("Starting and current fitness profiles are required.");
		}
		List<PlanAssessment.Improvement> comparisons = new ArrayList<>();
		for (DistanceBucket bucket : DistanceBucket.values()) {
			FitnessProfile.Distance start = distance(input.plan().startingProfile(), bucket);
			FitnessProfile.Distance current = distance(input.currentProfile(), bucket);
			add(comparisons, bucket, Statistic.BEST, start == null ? null : start.best(),
					current == null ? null : current.best());
			add(comparisons, bucket, Statistic.MEDIAN, start == null ? null : start.median(),
					current == null ? null : current.median());
		}

		int faster = 0;
		int slower = 0;
		int unchanged = 0;
		int newlyAvailable = 0;
		int unavailable = 0;
		for (PlanAssessment.Improvement comparison : comparisons) {
			Integer start = comparison.startTimeSec();
			Integer current = comparison.currentTimeSec();
			if (start == null) newlyAvailable++;
			else if (current == null) unavailable++;
			else if (current < start) faster++;
			else if (current > start) slower++;
			else unchanged++;
		}
		String summary = faster + slower + unchanged == 0 ? "No comparable starting and current results"
				: faster + " faster, " + slower + " slower, " + unchanged + " unchanged";
		if (newlyAvailable > 0) summary += ", " + newlyAvailable + " newly available";
		if (unavailable > 0) summary += ", " + unavailable + " no longer available";
		summary += ". Current results include all stored runs, not just runs during this plan.";
		return new PlanAssessment(summary, List.copyOf(comparisons));
	}

	private static FitnessProfile.Distance distance(FitnessProfile profile, DistanceBucket bucket) {
		return profile.distances().stream()
				.filter(distance -> bucket.label.equals(distance.label())
						&& Double.compare(bucket.distanceKm, distance.distanceKm()) == 0)
				.findFirst().orElse(null);
	}

	private static void add(List<PlanAssessment.Improvement> comparisons, DistanceBucket bucket,
			Statistic statistic, FitnessProfile.Timing start, FitnessProfile.Timing current) {
		if (start == null && current == null) return;
		comparisons.add(new PlanAssessment.Improvement(bucket.label, bucket.distanceKm, statistic,
				start == null ? null : start.timeSec(), current == null ? null : current.timeSec()));
	}
}
