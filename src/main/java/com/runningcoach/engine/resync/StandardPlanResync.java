package com.runningcoach.engine.resync;

import org.springframework.stereotype.Component;

import com.runningcoach.engine.UnimplementedStrategy;

@Component
public class StandardPlanResync extends UnimplementedStrategy<PlanResyncInput, PlanResyncResult>
		implements PlanResyncStrategy {
	@Override public String id() { return "standard"; }
	@Override public String name() { return "Standard"; }
}
