package com.runningcoach.service;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;

import org.springframework.stereotype.Service;

import com.runningcoach.model.AthleteSession;
import com.runningcoach.repository.AuthRepository;
import com.runningcoach.service.GoogleIdentityVerifier.GoogleIdentity;

@Service
public class AuthService {
	public static final Duration SESSION_DURATION = Duration.ofDays(30);
	private final AuthRepository repository;
	private final GoogleIdentityVerifier google;
	private final SecureRandom random = new SecureRandom();

	public AuthService(AuthRepository repository, GoogleIdentityVerifier google) {
		this.repository = repository;
		this.google = google;
	}

	public CreatedSession signIn(String credential) {
		GoogleIdentity identity = google.verify(credential);
		byte[] bytes = new byte[32];
		random.nextBytes(bytes);
		String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
		AthleteSession athlete = repository.createSession(identity.subject, identity.name,
				SecretEncryptionService.hashToken(token), Instant.now().plus(SESSION_DURATION));
		return new CreatedSession(token, athlete);
	}

	public Optional<AthleteSession> authenticate(String token) {
		if (token == null || token.isEmpty()) {
			return Optional.empty();
		}
		return repository.findSession(SecretEncryptionService.hashToken(token));
	}

	public void signOut(String token) {
		repository.deleteSession(SecretEncryptionService.hashToken(token));
	}

	public static class CreatedSession {
		public final String token;
		public final AthleteSession athlete;

		public CreatedSession(String token, AthleteSession athlete) {
			this.token = token;
			this.athlete = athlete;
		}
	}
}
