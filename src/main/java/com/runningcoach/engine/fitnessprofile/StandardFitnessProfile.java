package com.runningcoach.engine.fitnessprofile;

import org.springframework.stereotype.Component;

import com.runningcoach.engine.UnimplementedStrategy;

@Component
public class StandardFitnessProfile extends UnimplementedStrategy implements FitnessProfileStrategy {
	@Override public String id() { return "standard"; }
	@Override public String name() { return "Standard"; }
}
