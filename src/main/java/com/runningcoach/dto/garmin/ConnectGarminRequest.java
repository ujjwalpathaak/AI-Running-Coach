package com.runningcoach.dto.garmin;

public class ConnectGarminRequest {
	public String apiKey;

	public void setApiKey(Object apiKey) {
		this.apiKey = apiKey instanceof String value ? value : null;
	}
}
