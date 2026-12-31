package com.runningcoach.engine.fitnessprofile;

public enum DistanceBucket {
	FIVE_K("5K", 5),
	TEN_K("10K", 10),
	FIFTEEN_K("15K", 15),
	HALF_MARATHON("21K", 21.0975),
	MARATHON("42K", 42.195);

	/** GPS often records a race slightly short, so a run this close to a distance still counts for it. */
	static final double TOLERANCE_KM = 0.1;

	public final String label;
	public final double distanceKm;

	DistanceBucket(String label, double distanceKm) {
		this.label = label;
		this.distanceKm = distanceKm;
	}

	public boolean fits(double runDistanceKm) {
		return runDistanceKm >= distanceKm - TOLERANCE_KM;
	}
}
