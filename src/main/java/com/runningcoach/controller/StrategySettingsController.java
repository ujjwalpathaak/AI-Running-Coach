package com.runningcoach.controller;

import static com.runningcoach.interceptor.SessionAuthenticationInterceptor.ATHLETE_SESSION;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.runningcoach.annotation.RequireSession;
import com.runningcoach.engine.StrategySettingsService;
import com.runningcoach.engine.StrategySettingsService.InvalidSelectionException;
import com.runningcoach.model.AthleteSession;

@RestController
@RequestMapping("/api/engine/settings")
public class StrategySettingsController {
	private static final Logger log = LoggerFactory.getLogger(StrategySettingsController.class);
	private final StrategySettingsService service;

	public StrategySettingsController(StrategySettingsService service) {
		this.service = service;
	}

	@RequireSession
	@GetMapping
	public StrategySettingsService.Settings get(@RequestAttribute(ATHLETE_SESSION) AthleteSession session) {
		return service.get(session.athleteId);
	}

	@RequireSession
	@PutMapping
	public StrategySettingsService.Settings save(@RequestAttribute(ATHLETE_SESSION) AthleteSession session,
			@RequestBody UpdateSettings request) {
		service.save(session.athleteId, request.selections);
		return service.get(session.athleteId);
	}

	@ExceptionHandler({InvalidSelectionException.class, HttpMessageNotReadableException.class})
	ResponseEntity<Map<String, String>> invalidRequest(Exception ex) {
		String message = ex instanceof InvalidSelectionException ? ex.getMessage() : "Request body must be valid JSON.";
		return ResponseEntity.badRequest().body(Map.of("error", message));
	}

	@ExceptionHandler(CannotGetJdbcConnectionException.class)
	ResponseEntity<Map<String, String>> unavailable(Exception ex) {
		log.error("Unable to access strategy settings", ex);
		return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
				.body(Map.of("error", "Something went wrong. Please try again."));
	}

	public static class UpdateSettings {
		public Map<String, String> selections;
	}
}
