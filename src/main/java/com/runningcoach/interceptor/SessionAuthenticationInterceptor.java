package com.runningcoach.interceptor;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseCookie;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import com.runningcoach.annotation.RequireSession;
import com.runningcoach.model.AthleteSession;
import com.runningcoach.service.GarminService;

import tools.jackson.databind.json.JsonMapper;

@Component
public class SessionAuthenticationInterceptor implements HandlerInterceptor {
	public static final String ATHLETE_SESSION = "com.runningcoach.athleteSession";
	private static final Logger log = LoggerFactory.getLogger(SessionAuthenticationInterceptor.class);
	private final GarminService service;
	private final JsonMapper json;

	public SessionAuthenticationInterceptor(GarminService service, JsonMapper json) {
		this.service = service;
		this.json = json;
	}

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
			throws IOException {
		if (!(handler instanceof HandlerMethod method) || !method.hasMethodAnnotation(RequireSession.class)) {
			return true;
		}
		String token = sessionToken(request);
		Optional<AthleteSession> session;
		try {
			session = service.authenticate(token);
		} catch (CannotGetJdbcConnectionException ex) {
			log.error("Unable to authenticate session: database unavailable", ex);
			writeError(response, HttpStatus.SERVICE_UNAVAILABLE, Map.of("error", "Something went wrong. Please try again."));
			return false;
		}
		if (session.isEmpty()) {
			ResponseCookie cookie = ResponseCookie.from("arc_session", "")
					.path("/api").maxAge(Duration.ZERO).httpOnly(true).sameSite("Lax")
					.secure(request.isSecure() || "production".equals(System.getenv("NODE_ENV"))).build();
			response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
			String message = token == null || token.isEmpty()
					? "Sign in is required." : "Your session has expired. Sign in again.";
			writeError(response, HttpStatus.UNAUTHORIZED, Map.of("error", message, "code", "SESSION_REQUIRED"));
			return false;
		}
		request.setAttribute(ATHLETE_SESSION, session.get());
		return true;
	}

	private String sessionToken(HttpServletRequest request) {
		Cookie[] cookies = request.getCookies();
		if (cookies != null) {
			for (Cookie cookie : cookies) {
				if ("arc_session".equals(cookie.getName())) {
					return cookie.getValue();
				}
			}
		}
		return null;
	}

	private void writeError(HttpServletResponse response, HttpStatus status, Map<String, String> body)
			throws IOException {
		response.setStatus(status.value());
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		json.writeValue(response.getOutputStream(), body);
	}
}
