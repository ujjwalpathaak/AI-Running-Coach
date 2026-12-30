package com.runningcoach.engine;

public interface EngineStrategy {
	EngineStage stage();
	String id();
	String name();
	boolean implemented();
	void execute();
}
