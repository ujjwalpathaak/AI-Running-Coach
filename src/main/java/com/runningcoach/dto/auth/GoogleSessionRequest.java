package com.runningcoach.dto.auth;

public class GoogleSessionRequest {
	public String credential;

	public void setCredential(Object credential) {
		this.credential = credential instanceof String value ? value : null;
	}
}
