package com.runningcoach;

import org.junit.jupiter.api.Test;

import com.runningcoach.service.SecretEncryptionService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class SecretEncryptionServiceTests {
	@Test
	void hashesSessionToken() {
		assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
				SecretEncryptionService.hashToken("abc"));
	}

	@Test
	void decryptsNodeEnvelopeAndRoundTrips() {
		SecretEncryptionService encryption = new SecretEncryptionService("aa".repeat(32));
		String nodeEnvelope = "v1:111111111111111111111111:528eb98c5a8257d15822709d64a39a3c:4ee56eb8ecfa15809f9c916668edf8";
		assertEquals("test-garmin-key", encryption.decrypt(nodeEnvelope));
		String encrypted = encryption.encrypt("test-garmin-key");
		assertNotEquals(nodeEnvelope, encrypted);
		assertEquals("test-garmin-key", encryption.decrypt(encrypted));
		assertEquals("test-llm-key", encryption.decrypt(encryption.encrypt("test-llm-key")));
	}

	@Test
	void rejectsMissingKeyAndTamperedCiphertext() {
		assertThrows(IllegalStateException.class, () -> new SecretEncryptionService("").encrypt("key"));
		SecretEncryptionService encryption = new SecretEncryptionService("aa".repeat(32));
		String tampered = "v1:111111111111111111111111:528eb98c5a8257d15822709d64a39a3c:4fe56eb8ecfa15809f9c916668edf8";
		assertThrows(IllegalStateException.class, () -> encryption.decrypt(tampered));
	}
}
