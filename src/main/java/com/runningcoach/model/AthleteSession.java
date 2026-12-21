package com.runningcoach.model;

import java.util.UUID;

public class AthleteSession {
	public final UUID athleteId;
	public final String googleSubject;
	public final String name;

	public AthleteSession(UUID athleteId, String googleSubject, String name) {
		this.athleteId = athleteId;
		this.googleSubject = googleSubject;
		this.name = name;
	}
}
