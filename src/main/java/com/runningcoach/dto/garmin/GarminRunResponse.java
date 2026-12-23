package com.runningcoach.dto.garmin;

public class GarminRunResponse {
	public String id;
	public String name;
	public String startTime;
	public double distanceKm;
	public int durationSec;
	public Double avgPaceSecPerKm;
	public Integer avgHr;
	public String activityType;

	public GarminRunResponse(String id, String name, String startTime, double distanceKm, int durationSec,
			Double avgPaceSecPerKm, Integer avgHr, String activityType) {
		this.id = id;
		this.name = name;
		this.startTime = startTime;
		this.distanceKm = distanceKm;
		this.durationSec = durationSec;
		this.avgPaceSecPerKm = avgPaceSecPerKm;
		this.avgHr = avgHr;
		this.activityType = activityType;
	}
}
