package com.runningcoach.interceptor;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import tools.jackson.databind.json.JsonMapper;

@Component
public class AuthOriginInterceptor implements HandlerInterceptor {
	private final List<String> origins;
	private final JsonMapper json;

	public AuthOriginInterceptor(@Value("${CLIENT_ORIGINS:http://localhost:5173}") String configuredOrigins,
			JsonMapper json) {
		this.origins = Arrays.stream(configuredOrigins.split(",")).map(String::trim)
				.filter(origin -> !origin.isEmpty()).toList();
		if (origins.contains("*")) {
			throw new IllegalArgumentException("CLIENT_ORIGINS must contain exact origins, not '*'.");
		}
		this.json = json;
	}

	public String[] allowedOrigins() {
		return origins.toArray(String[]::new);
	}

	@Override
	public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
			throws IOException {
		String origin = request.getHeader("Origin");
		if ((request.getMethod().equals("POST") || request.getMethod().equals("PUT")
				|| request.getMethod().equals("DELETE"))
				&& (origin == null || !origins.contains(origin))) {
			response.setStatus(HttpStatus.FORBIDDEN.value());
			response.setContentType(MediaType.APPLICATION_JSON_VALUE);
			json.writeValue(response.getOutputStream(), Map.of("error", "Request origin is not allowed."));
			return false;
		}
		return true;
	}
}
