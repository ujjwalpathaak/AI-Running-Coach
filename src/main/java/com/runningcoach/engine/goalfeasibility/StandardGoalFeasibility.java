package com.runningcoach.engine.goalfeasibility;

import org.springframework.stereotype.Component;

import com.runningcoach.engine.UnimplementedStrategy;

@Component
public class StandardGoalFeasibility extends UnimplementedStrategy implements GoalFeasibilityStrategy {
	@Override public String id() { return "standard"; }
	@Override public String name() { return "Standard"; }
}
