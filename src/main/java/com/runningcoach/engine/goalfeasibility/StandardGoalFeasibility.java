package com.runningcoach.engine.goalfeasibility;

import org.springframework.stereotype.Component;

import com.runningcoach.engine.Outcome;
import com.runningcoach.engine.UnimplementedStrategy;

@Component
public class StandardGoalFeasibility extends UnimplementedStrategy<GoalFeasibilityInput, Outcome<GoalTargets>>
		implements GoalFeasibilityStrategy {
	@Override public String id() { return "standard"; }
	@Override public String name() { return "Standard"; }
}
