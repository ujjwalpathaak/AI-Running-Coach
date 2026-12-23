package com.runningcoach.controller;

import static com.runningcoach.interceptor.SessionAuthenticationInterceptor.ATHLETE_SESSION;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.runningcoach.annotation.RequireSession;
import com.runningcoach.dto.garmin.GarminRunsResponse;
import com.runningcoach.model.AthleteSession;
import com.runningcoach.service.GarminRunsService;

@RestController
public class GarminRunsController {
	private static final Logger log = LoggerFactory.getLogger(GarminRunsController.class);
	private final GarminRunsService service;

	public GarminRunsController(GarminRunsService service) {
		this.service = service;
	}

	@RequireSession
	@GetMapping("/api/garmin/runs")
	public GarminRunsResponse list(@RequestAttribute(ATHLETE_SESSION) AthleteSession session,
			@RequestParam(required = false) String startDate, @RequestParam(required = false) String endDate,
			@RequestParam(required = false) String limit) {
		LocalDate start = date(startDate, "startDate");
		LocalDate end = date(endDate, "endDate");
		if (start != null && end != null && start.isAfter(end)) {
			throw new InvalidFilterException("startDate must be on or before endDate.");
		}
		return service.list(session, start, end, limit(limit));
	}

	private static LocalDate date(String value, String name) {
		if (value == null) return null;
		if (value.isBlank()) throw new InvalidFilterException(name + " is required.");
		try {
			if (value.matches("\\d{4}-\\d{2}-\\d{2}")) return LocalDate.parse(value);
		} catch (DateTimeParseException ex) {
			throw new InvalidFilterException(name + " must be a valid date in YYYY-MM-DD format.");
		}
		throw new InvalidFilterException(name + " must be a valid date in YYYY-MM-DD format.");
	}

	private static Integer limit(String value) {
		if (value == null) return null;
		if (value.isBlank()) throw new InvalidFilterException("limit is required.");
		try {
			double number = Double.parseDouble(value);
			if (!Double.isFinite(number)) throw new NumberFormatException();
			if (number < 1 || number != Math.floor(number)) {
				throw new InvalidFilterException("limit must be a positive integer.");
			}
			return number >= Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) number;
		} catch (NumberFormatException ex) {
			throw new InvalidFilterException("limit must be a finite number.");
		}
	}

	@ExceptionHandler(InvalidFilterException.class)
	ResponseEntity<Map<String, String>> invalidFilter(InvalidFilterException ex) {
		return ResponseEntity.badRequest().body(Map.of("error", ex.getMessage()));
	}

	@ExceptionHandler({RedisConnectionFailureException.class, CannotGetJdbcConnectionException.class})
	ResponseEntity<Map<String, String>> serviceUnavailable(Exception ex) {
		log.error("Garmin runs service is unavailable", ex);
		return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
				.body(Map.of("error", "Something went wrong. Please try again."));
	}

	private static class InvalidFilterException extends IllegalArgumentException {
		InvalidFilterException(String message) {
			super(message);
		}
	}
}
