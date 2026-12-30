package com.runningcoach.engine;

public abstract class UnimplementedStrategy<I, O> implements EngineStrategy<I, O> {
	@Override
	public boolean implemented() {
		return false;
	}

	@Override
	public O execute(I input) {
		throw new StrategyNotImplementedException(name() + " is not implemented.");
	}
}
