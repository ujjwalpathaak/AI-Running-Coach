package com.runningcoach.service;

import java.io.IOException;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GooglePublicKeysManager;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.client.json.webtoken.JsonWebSignature;
import com.runningcoach.service.GoogleIdentityVerifier.GoogleVerificationUnavailableException;
import com.runningcoach.service.GoogleIdentityVerifier.InvalidGoogleCredentialException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GoogleIdentityVerifierTests {
	private KeyPair keyPair;
	private GooglePublicKeysManager publicKeys;
	private GoogleIdentityVerifier verifier;

	@BeforeEach
	void setup() throws Exception {
		KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
		generator.initialize(2048);
		keyPair = generator.generateKeyPair();
		publicKeys = mock(GooglePublicKeysManager.class);
		when(publicKeys.getPublicKeys()).thenReturn(List.of(keyPair.getPublic()));
		verifier = new GoogleIdentityVerifier("client-id", publicKeys);
	}

	@Test
	void verifiesSignedGoogleIdentity() throws Exception {
		var identity = verifier.verify(token("https://accounts.google.com", "client-id",
				Instant.now().plusSeconds(3600).getEpochSecond(), keyPair));
		assertEquals("google-subject", identity.subject);
		assertEquals("Runner Name", identity.name);
	}

	@Test
	void rejectsInvalidIssuerAudienceExpirationAndSignature() throws Exception {
		long validUntil = Instant.now().plusSeconds(3600).getEpochSecond();
		KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
		generator.initialize(2048);
		KeyPair otherKey = generator.generateKeyPair();
		for (String token : List.of(
				token("https://example.test", "client-id", validUntil, keyPair),
				token("https://accounts.google.com", "other-client", validUntil, keyPair),
				token("https://accounts.google.com", "client-id", Instant.now().minusSeconds(3600).getEpochSecond(), keyPair),
				token("https://accounts.google.com", "client-id", null, keyPair),
				token("https://accounts.google.com", "client-id", validUntil, otherKey),
				"not-a-token", "a.b.c", "....")) {
			assertThrows(InvalidGoogleCredentialException.class, () -> verifier.verify(token));
		}
	}

	@Test
	void reportsMissingConfigurationAndKeyServiceFailure() throws Exception {
		assertThrows(GoogleVerificationUnavailableException.class,
				() -> new GoogleIdentityVerifier("", publicKeys).verify("token"));
		when(publicKeys.getPublicKeys()).thenThrow(new IOException("key service unavailable"));
		String token = token("https://accounts.google.com", "client-id",
				Instant.now().plusSeconds(3600).getEpochSecond(), keyPair);
		assertThrows(GoogleVerificationUnavailableException.class, () -> verifier.verify(token));
	}

	private String token(String issuer, String audience, Long expires, KeyPair signingKey) throws Exception {
		var header = new JsonWebSignature.Header().setAlgorithm("RS256").setType("JWT");
		var payload = new GoogleIdToken.Payload().setIssuer(issuer).setAudience(audience)
				.setSubject("google-subject").setIssuedAtTimeSeconds(Instant.now().getEpochSecond())
				.setExpirationTimeSeconds(expires);
		payload.set("name", "Runner Name");
		return JsonWebSignature.signUsingRsaSha256(signingKey.getPrivate(), GsonFactory.getDefaultInstance(), header, payload);
	}
}
