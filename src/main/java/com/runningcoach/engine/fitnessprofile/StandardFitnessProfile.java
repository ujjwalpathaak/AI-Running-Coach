package com.runningcoach.engine.fitnessprofile;

import org.springframework.stereotype.Component;

import com.runningcoach.engine.Outcome;
import com.runningcoach.engine.UnimplementedStrategy;

@Component
public class StandardFitnessProfile extends UnimplementedStrategy<FitnessProfileInput, Outcome<FitnessProfile>>
		implements FitnessProfileStrategy {
	@Override public String id() { return "standard"; }
	@Override public String name() { return "Standard"; }
}
