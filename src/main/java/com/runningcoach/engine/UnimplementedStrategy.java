package com.runningcoach.engine;

public abstract class UnimplementedStrategy implements EngineStrategy {
	@Override
	public boolean implemented() {
		return false;
	}

	@Override
	public void execute() {
		throw new UnsupportedOperationException(name() + " is not implemented.");
	}
}
