package com.runningcoach.engine;

public enum EngineStage {
	GOAL_FEASIBILITY("Goal Setup and Feasibility Check"),
	INITIAL_PLAN("Initial Plan"),
	PLAN_RESYNC("Resync and Change Plan"),
	PLAN_COMPLETION("Plan Completion");

	public final String label;

	EngineStage(String label) {
		this.label = label;
	}
}
