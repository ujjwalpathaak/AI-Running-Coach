package com.runningcoach.service;

import java.time.Duration;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseCookie;

public class SessionCookies {
	public static final String NAME = "arc_session";

	public static ResponseCookie create(HttpServletRequest request, String token) {
		return cookie(request, token, AuthService.SESSION_DURATION);
	}

	public static ResponseCookie clear(HttpServletRequest request) {
		return cookie(request, "", Duration.ZERO);
	}

	private static ResponseCookie cookie(HttpServletRequest request, String value, Duration maxAge) {
		return ResponseCookie.from(NAME, value).path("/api").maxAge(maxAge).httpOnly(true).sameSite("Lax")
				.secure(request.isSecure() || "production".equals(System.getenv("NODE_ENV"))).build();
	}
}
