package com.runningcoach.dto.garmin;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

public class GarminRunsResponse {
	public boolean configured;
	public String setupUrl = "https://connect.garmin.com/app/settings/personalApiToken";
	public String source = "database+garmin-personal-api";
	public List<GarminRunResponse> runs;
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public String syncError;

	public GarminRunsResponse(boolean configured, List<GarminRunResponse> runs, String syncError) {
		this.configured = configured;
		this.runs = runs;
		this.syncError = syncError;
	}
}
