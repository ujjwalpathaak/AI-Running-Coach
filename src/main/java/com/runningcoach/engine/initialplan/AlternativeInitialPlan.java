package com.runningcoach.engine.initialplan;

import org.springframework.stereotype.Component;

import com.runningcoach.engine.UnimplementedStrategy;

@Component
public class AlternativeInitialPlan extends UnimplementedStrategy<InitialPlanInput, PlanSchedule>
		implements InitialPlanStrategy {
	@Override public String id() { return "alternative"; }
	@Override public String name() { return "Alternative Plan"; }
}
