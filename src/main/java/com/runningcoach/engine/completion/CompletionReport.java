package com.runningcoach.engine.completion;

import com.runningcoach.engine.fitnessprofile.FitnessProfile;

public record CompletionReport(FitnessProfile startingProfile, FitnessProfile currentProfile,
		PlanAssessment assessment) {
}
