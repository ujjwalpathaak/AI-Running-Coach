package com.runningcoach.controller;

import static com.runningcoach.interceptor.SessionAuthenticationInterceptor.ATHLETE_SESSION;

import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.runningcoach.annotation.RequireSession;
import com.runningcoach.dto.auth.GoogleSessionRequest;
import com.runningcoach.dto.auth.SessionResponse;
import com.runningcoach.dto.auth.SignOutResponse;
import com.runningcoach.model.AthleteSession;
import com.runningcoach.service.AuthService;
import com.runningcoach.service.GoogleIdentityVerifier.GoogleVerificationUnavailableException;
import com.runningcoach.service.GoogleIdentityVerifier.InvalidGoogleCredentialException;
import com.runningcoach.service.SessionCookies;

@RestController
@RequestMapping("/api/auth/session")
public class AuthController {
	private static final Logger log = LoggerFactory.getLogger(AuthController.class);
	private final AuthService service;

	public AuthController(AuthService service) {
		this.service = service;
	}

	@PostMapping
	public ResponseEntity<SessionResponse> signIn(@RequestBody GoogleSessionRequest body, HttpServletRequest request) {
		if (body.credential == null || body.credential.isBlank()) {
			throw new InvalidRequestException("Google credential is required.");
		}
		String credential = body.credential.trim();
		if (credential.length() > 16_384) {
			throw new InvalidRequestException("Google credential is too long.");
		}
		AuthService.CreatedSession created = service.signIn(credential);
		return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, SessionCookies.create(request, created.token).toString())
				.body(new SessionResponse(created.athlete));
	}

	@RequireSession
	@GetMapping
	public SessionResponse current(@RequestAttribute(ATHLETE_SESSION) AthleteSession session) {
		return new SessionResponse(session);
	}

	@RequireSession
	@DeleteMapping
	public ResponseEntity<SignOutResponse> signOut(@CookieValue(SessionCookies.NAME) String token,
			HttpServletRequest request) {
		service.signOut(token);
		return ResponseEntity.ok().header(HttpHeaders.SET_COOKIE, SessionCookies.clear(request).toString())
				.body(new SignOutResponse());
	}

	@ExceptionHandler({InvalidRequestException.class, HttpMessageNotReadableException.class})
	ResponseEntity<Map<String, String>> invalidRequest(Exception ex) {
		String message = ex instanceof InvalidRequestException ? ex.getMessage() : "Request body must be an object.";
		return error(HttpStatus.BAD_REQUEST, message);
	}

	@ExceptionHandler(InvalidGoogleCredentialException.class)
	ResponseEntity<Map<String, String>> invalidCredential(InvalidGoogleCredentialException ex) {
		return error(HttpStatus.UNAUTHORIZED, ex.getMessage());
	}

	@ExceptionHandler({GoogleVerificationUnavailableException.class, CannotGetJdbcConnectionException.class})
	ResponseEntity<Map<String, String>> unavailable(Exception ex) {
		log.error("Unable to process authentication request", ex);
		return error(HttpStatus.SERVICE_UNAVAILABLE, "Something went wrong. Please try again.");
	}

	private ResponseEntity<Map<String, String>> error(HttpStatus status, String message) {
		return ResponseEntity.status(status).body(Map.of("error", message));
	}

	private static class InvalidRequestException extends IllegalArgumentException {
		InvalidRequestException(String message) {
			super(message);
		}
	}
}
