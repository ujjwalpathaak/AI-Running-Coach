package com.runningcoach.engine.completion;

import org.springframework.stereotype.Component;

import com.runningcoach.engine.UnimplementedStrategy;

@Component
public class StandardPlanCompletion extends UnimplementedStrategy<PlanCompletionInput, PlanAssessment>
		implements PlanCompletionStrategy {
	@Override public String id() { return "standard"; }
	@Override public String name() { return "Standard"; }
}
