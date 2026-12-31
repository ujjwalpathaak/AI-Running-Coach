package com.runningcoach.controller;

import static com.runningcoach.interceptor.SessionAuthenticationInterceptor.ATHLETE_SESSION;

import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.runningcoach.annotation.RequireSession;
import com.runningcoach.model.AthleteSession;
import com.runningcoach.service.AiCoachService;
import com.runningcoach.service.AiCoachService.ChatRequest;
import com.runningcoach.service.AiCoachService.ChatResponse;
import com.runningcoach.service.AiCoachService.ConfigurationException;
import com.runningcoach.service.AiCoachService.InvalidRequestException;
import com.runningcoach.service.GeminiClient.GeminiException;

@RestController
@RequestMapping("/api/engine/ai")
public class AiCoachController {
	private static final Logger log = LoggerFactory.getLogger(AiCoachController.class);
	private final AiCoachService service;

	public AiCoachController(AiCoachService service) {
		this.service = service;
	}

	@RequireSession
	@GetMapping("/connection")
	public Map<String, Boolean> status(@RequestAttribute(ATHLETE_SESSION) AthleteSession session) {
		return Map.of("connected", service.connected(session.athleteId));
	}

	@RequireSession
	@PutMapping("/connection")
	public Map<String, Boolean> connect(@RequestAttribute(ATHLETE_SESSION) AthleteSession session,
			@RequestBody KeyRequest request) {
		service.connect(session.athleteId, request.apiKey());
		return Map.of("connected", true);
	}

	@RequireSession
	@DeleteMapping("/connection")
	public Map<String, Boolean> disconnect(@RequestAttribute(ATHLETE_SESSION) AthleteSession session) {
		return Map.of("disconnected", service.disconnect(session.athleteId));
	}

	@RequireSession
	@PostMapping("/chat")
	public ChatResponse chat(@RequestAttribute(ATHLETE_SESSION) AthleteSession session,
			@RequestBody ChatRequest request) {
		return service.chat(session.athleteId, request);
	}

	@ExceptionHandler(InvalidRequestException.class)
	ResponseEntity<Map<String, String>> invalid(InvalidRequestException ex) {
		return error(HttpStatus.BAD_REQUEST, ex.getMessage());
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	ResponseEntity<Map<String, String>> unreadable() {
		return error(HttpStatus.BAD_REQUEST, "Check the request and try again.");
	}

	@ExceptionHandler(GeminiException.class)
	ResponseEntity<Map<String, String>> gemini(GeminiException ex) {
		return error(HttpStatus.valueOf(ex.status()), ex.getMessage());
	}

	@ExceptionHandler({ConfigurationException.class, CannotGetJdbcConnectionException.class})
	ResponseEntity<Map<String, String>> unavailable(Exception ex) {
		log.error("AI coach service is unavailable ({})", ex.getClass().getSimpleName());
		return error(HttpStatus.SERVICE_UNAVAILABLE, "AI coach is unavailable. Check the server configuration.");
	}

	private static ResponseEntity<Map<String, String>> error(HttpStatus status, String message) {
		return ResponseEntity.status(status).body(Map.of("error", message));
	}

	public static class KeyRequest {
		private String apiKey;

		public void setApiKey(Object value) {
			apiKey = value instanceof String text ? text : null;
		}

		public String apiKey() {
			return apiKey;
		}
	}
}
