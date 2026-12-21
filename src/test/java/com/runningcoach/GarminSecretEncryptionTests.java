package com.runningcoach;

import org.junit.jupiter.api.Test;

import com.runningcoach.service.GarminSecretEncryption;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class GarminSecretEncryptionTests {
	@Test
	void decryptsNodeEnvelopeAndRoundTrips() {
		GarminSecretEncryption encryption = new GarminSecretEncryption("aa".repeat(32));
		String nodeEnvelope = "v1:111111111111111111111111:528eb98c5a8257d15822709d64a39a3c:4ee56eb8ecfa15809f9c916668edf8";
		assertEquals("test-garmin-key", encryption.decrypt(nodeEnvelope));
		String encrypted = encryption.encrypt("test-garmin-key");
		assertNotEquals(nodeEnvelope, encrypted);
		assertEquals("test-garmin-key", encryption.decrypt(encrypted));
	}

	@Test
	void rejectsMissingKeyAndTamperedCiphertext() {
		assertThrows(IllegalStateException.class, () -> new GarminSecretEncryption("").encrypt("key"));
		GarminSecretEncryption encryption = new GarminSecretEncryption("aa".repeat(32));
		String tampered = "v1:111111111111111111111111:528eb98c5a8257d15822709d64a39a3c:4fe56eb8ecfa15809f9c916668edf8";
		assertThrows(IllegalStateException.class, () -> encryption.decrypt(tampered));
	}
}
