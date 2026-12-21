package com.runningcoach.model;

import java.util.UUID;

public class AthleteSession {
	public final UUID athleteId;
	public final String googleSubject;

	public AthleteSession(UUID athleteId, String googleSubject) {
		this.athleteId = athleteId;
		this.googleSubject = googleSubject;
	}
}
