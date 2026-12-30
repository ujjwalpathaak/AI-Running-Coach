package com.runningcoach.engine.initialplan;

import org.springframework.stereotype.Component;

import com.runningcoach.engine.UnimplementedStrategy;

@Component
public class StandardInitialPlan extends UnimplementedStrategy<InitialPlanInput, PlanSchedule>
		implements InitialPlanStrategy {
	@Override public String id() { return "standard"; }
	@Override public String name() { return "Standard Plan"; }
}
