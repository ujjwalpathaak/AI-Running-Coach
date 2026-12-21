package com.runningcoach.controller;

import static com.runningcoach.interceptor.SessionAuthenticationInterceptor.ATHLETE_SESSION;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.runningcoach.annotation.RequireSession;
import com.runningcoach.dto.garmin.ConnectGarminRequest;
import com.runningcoach.dto.garmin.ConnectGarminResponse;
import com.runningcoach.dto.garmin.DisconnectGarminResponse;
import com.runningcoach.dto.garmin.GarminStatusResponse;
import com.runningcoach.model.AthleteSession;
import com.runningcoach.service.GarminApiClient.GarminApiException;
import com.runningcoach.service.SecretEncryptionService.MissingEncryptionKeyException;
import com.runningcoach.service.GarminService;
import com.runningcoach.service.GarminService.InvalidKeyException;

@RestController
@RequestMapping("/api/garmin")
public class GarminController {
	private static final Logger log = LoggerFactory.getLogger(GarminController.class);
	private static final String SOMETHING_WENT_WRONG = "Something went wrong. Please try again.";
	private final GarminService service;

	public GarminController(GarminService service) {
		this.service = service;
	}

	@RequireSession
	@GetMapping("/status")
	public GarminStatusResponse status(@RequestAttribute(ATHLETE_SESSION) AthleteSession session) {
		return service.status(session);
	}

	@RequireSession
	@PutMapping("/connection")
	public ConnectGarminResponse connect(@RequestAttribute(ATHLETE_SESSION) AthleteSession session,
			@RequestBody ConnectGarminRequest body) {
		return new ConnectGarminResponse(true, service.connect(session, body.apiKey));
	}

	@RequireSession
	@DeleteMapping("/connection")
	public DisconnectGarminResponse disconnect(@RequestAttribute(ATHLETE_SESSION) AthleteSession session) {
		return new DisconnectGarminResponse(service.disconnect(session));
	}

	@ExceptionHandler({InvalidKeyException.class, HttpMessageNotReadableException.class})
	ResponseEntity<Map<String, String>> invalidRequest(Exception ex) {
		String message = ex instanceof InvalidKeyException ? ex.getMessage() : "Request body must be a valid object.";
		return error(HttpStatus.BAD_REQUEST, message);
	}

	@ExceptionHandler(GarminApiException.class)
	ResponseEntity<Map<String, String>> garminError(GarminApiException ex) {
		if (ex.status() == HttpStatus.BAD_REQUEST.value()) {
			return error(HttpStatus.BAD_REQUEST, "Garmin rejected this Personal API key.");
		}
		log.error("Garmin API request failed: {}", ex.getMessage());
		return error(HttpStatus.valueOf(ex.status()), SOMETHING_WENT_WRONG);
	}

	@ExceptionHandler({MissingEncryptionKeyException.class, RedisConnectionFailureException.class,
			CannotGetJdbcConnectionException.class})
	ResponseEntity<Map<String, String>> serviceUnavailable(Exception ex) {
		log.error("Garmin service is unavailable", ex);
		return error(HttpStatus.SERVICE_UNAVAILABLE, SOMETHING_WENT_WRONG);
	}

	private ResponseEntity<Map<String, String>> error(HttpStatus status, String message) {
		return ResponseEntity.status(status).body(Map.of("error", message));
	}

}
