package com.runningcoach.dto.garmin;

public class ConnectGarminResponse {
	public boolean connected;
	public String connectedAt;

	public ConnectGarminResponse(boolean connected, String connectedAt) {
		this.connected = connected;
		this.connectedAt = connectedAt;
	}
}
