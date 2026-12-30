package com.runningcoach.engine;

public interface EngineStrategy<I, O> {
	EngineStage stage();
	String id();
	String name();
	boolean implemented();
	O execute(I input);
}
