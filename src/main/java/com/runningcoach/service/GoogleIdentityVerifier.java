package com.runningcoach.service;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.googleapis.auth.oauth2.GooglePublicKeysManager;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;

@Service
public class GoogleIdentityVerifier {
	private final String clientId;
	private final GoogleIdTokenVerifier verifier;

	@Autowired
	public GoogleIdentityVerifier(@Value("${GOOGLE_CLIENT_ID:}") String clientId) {
		this(clientId, new GooglePublicKeysManager(new NetHttpTransport(), GsonFactory.getDefaultInstance()));
	}

	GoogleIdentityVerifier(String clientId, GooglePublicKeysManager publicKeys) {
		this.clientId = clientId.trim();
		this.verifier = new GoogleIdTokenVerifier.Builder(publicKeys)
				.setAudience(List.of(this.clientId)).build();
	}

	public GoogleIdentity verify(String credential) {
		if (clientId.isEmpty()) {
			throw new GoogleVerificationUnavailableException("Google authentication is not configured.", null);
		}
		GoogleIdToken token;
		try {
			token = GoogleIdToken.parse(GsonFactory.getDefaultInstance(), credential);
		} catch (IOException | IllegalArgumentException ex) {
			throw new InvalidGoogleCredentialException();
		}
		try {
			GoogleIdToken.Payload payload = token.getPayload();
			if (payload == null || payload.getSubject() == null || payload.getSubject().isBlank()
					|| payload.getIssuedAtTimeSeconds() == null || payload.getExpirationTimeSeconds() == null
					|| !verifier.verify(token)) {
				throw new InvalidGoogleCredentialException();
			}
			Object nameClaim = payload.get("name");
			String name = nameClaim instanceof String value && !value.isBlank() ? value.trim() : "Runner";
			return new GoogleIdentity(payload.getSubject(), name);
		} catch (GeneralSecurityException | IllegalArgumentException ex) {
			throw new InvalidGoogleCredentialException();
		} catch (IOException ex) {
			throw new GoogleVerificationUnavailableException("Google token verification is unavailable.", ex);
		}
	}

	public static class GoogleIdentity {
		public final String subject;
		public final String name;

		public GoogleIdentity(String subject, String name) {
			this.subject = subject;
			this.name = name;
		}
	}

	public static class InvalidGoogleCredentialException extends RuntimeException {
		public InvalidGoogleCredentialException() {
			super("Google ID token is invalid or expired.");
		}
	}

	public static class GoogleVerificationUnavailableException extends RuntimeException {
		public GoogleVerificationUnavailableException(String message, Throwable cause) {
			super(message, cause);
		}
	}
}
