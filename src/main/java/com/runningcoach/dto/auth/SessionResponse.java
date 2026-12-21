package com.runningcoach.dto.auth;

import java.util.UUID;

import com.runningcoach.model.AthleteSession;

public class SessionResponse {
	public boolean authenticated = true;
	public Athlete athlete;

	public SessionResponse(AthleteSession session) {
		this.athlete = new Athlete(session.athleteId, session.name);
	}

	public static class Athlete {
		public UUID id;
		public String name;

		public Athlete(UUID id, String name) {
			this.id = id;
			this.name = name;
		}
	}
}
