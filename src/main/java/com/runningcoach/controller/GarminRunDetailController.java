package com.runningcoach.controller;

import static com.runningcoach.interceptor.SessionAuthenticationInterceptor.ATHLETE_SESSION;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.runningcoach.annotation.RequireSession;
import com.runningcoach.model.AthleteSession;
import com.runningcoach.service.GarminApiClient.GarminApiException;
import com.runningcoach.service.GarminRunDetailService;
import com.runningcoach.service.GarminRunDetailService.ConnectionUnavailableException;
import com.runningcoach.service.GarminRunDetailService.InvalidRequestException;
import com.runningcoach.service.GarminRunDetailService.NotConnectedException;

@RestController
public class GarminRunDetailController {
	private static final Logger log = LoggerFactory.getLogger(GarminRunDetailController.class);
	private final GarminRunDetailService service;

	public GarminRunDetailController(GarminRunDetailService service) {
		this.service = service;
	}

	@RequireSession
	@GetMapping("/api/garmin/runs/{id}")
	public Map<String, Object> detail(@RequestAttribute(ATHLETE_SESSION) AthleteSession session,
			@PathVariable String id, @RequestParam(required = false) String refresh) {
		boolean force = false;
		if (refresh != null) {
			if (refresh.equals("1") || refresh.equals("true")) force = true;
			else if (!refresh.equals("0") && !refresh.equals("false")) {
				throw new InvalidRequestException("refresh must be true, false, 1, or 0.");
			}
		}
		return service.detail(session, id, force);
	}

	@ExceptionHandler(InvalidRequestException.class)
	ResponseEntity<Map<String, String>> invalid(InvalidRequestException ex) {
		return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
	}

	@ExceptionHandler(NotConnectedException.class)
	ResponseEntity<Map<String, Object>> disconnected() {
		return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of(
				"configured", false, "error", "Connect your Garmin Personal API key to access your runs.",
				"setupUrl", "https://connect.garmin.com/app/settings/personalApiToken"));
	}

	@ExceptionHandler(GarminApiException.class)
	ResponseEntity<Map<String, String>> garminError(GarminApiException ex) {
		log.warn("Garmin run detail request failed: {}", ex.getMessage());
		HttpStatus status = ex.status() == 404 ? HttpStatus.NOT_FOUND : HttpStatus.BAD_GATEWAY;
		return ResponseEntity.status(status).body(Map.of("error",
				status == HttpStatus.NOT_FOUND ? "Garmin activity not found." : "Could not load Garmin activity."));
	}

	@ExceptionHandler({ConnectionUnavailableException.class, RedisConnectionFailureException.class,
			CannotGetJdbcConnectionException.class})
	ResponseEntity<Map<String, String>> unavailable(Exception ex) {
		log.error("Garmin run detail service is unavailable", ex);
		return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
				.body(Map.of("error", "Something went wrong. Please try again."));
	}
}
