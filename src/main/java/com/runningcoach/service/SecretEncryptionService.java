package com.runningcoach.service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.HexFormat;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class SecretEncryptionService {
	private static final int NONCE_BYTES = 12;
	private static final int TAG_BYTES = 16;
	private final String configuredKey;
	private final String configurationName;
	private final SecureRandom random = new SecureRandom();

	@Autowired
	public SecretEncryptionService(@Value("${GARMIN_KEY_ENCRYPTION_KEY:}") String configuredKey) {
		this(configuredKey, "GARMIN_KEY_ENCRYPTION_KEY");
	}

	public SecretEncryptionService(String configuredKey, String configurationName) {
		this.configuredKey = configuredKey.trim();
		this.configurationName = configurationName;
	}

	public static String hashToken(String token) {
		try {
			return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
					.digest(token.getBytes(StandardCharsets.UTF_8)));
		} catch (NoSuchAlgorithmException ex) {
			throw new IllegalStateException("SHA-256 is unavailable", ex);
		}
	}

	public String encrypt(String plaintext) {
		byte[] key = key();
		byte[] nonce = new byte[NONCE_BYTES];
		random.nextBytes(nonce);
		try {
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
			byte[] encrypted = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
			byte[] ciphertext = Arrays.copyOf(encrypted, encrypted.length - TAG_BYTES);
			byte[] tag = Arrays.copyOfRange(encrypted, encrypted.length - TAG_BYTES, encrypted.length);
			HexFormat hex = HexFormat.of();
			return "v1:" + hex.formatHex(nonce) + ":" + hex.formatHex(tag) + ":" + hex.formatHex(ciphertext);
		} catch (GeneralSecurityException ex) {
			throw new IllegalStateException("Could not encrypt the secret.", ex);
		}
	}

	public String decrypt(String envelope) {
		String[] parts = envelope.split(":", -1);
		if (parts.length != 4 || !parts[0].equals("v1")
				|| !parts[1].matches("[a-fA-F0-9]{24}")
				|| !parts[2].matches("[a-fA-F0-9]{32}")
				|| !parts[3].matches("(?:[a-fA-F0-9]{2})*")) {
			throw new IllegalArgumentException("Stored secret has an invalid encrypted format.");
		}
		byte[] key = key();
		HexFormat hex = HexFormat.of();
		byte[] nonce = hex.parseHex(parts[1]);
		byte[] tag = hex.parseHex(parts[2]);
		byte[] ciphertext = hex.parseHex(parts[3]);
		byte[] encrypted = Arrays.copyOf(ciphertext, ciphertext.length + tag.length);
		System.arraycopy(tag, 0, encrypted, ciphertext.length, tag.length);
		try {
			Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
			cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
			return new String(cipher.doFinal(encrypted), StandardCharsets.UTF_8);
		} catch (GeneralSecurityException ex) {
			throw new IllegalStateException("Could not decrypt the stored secret. Check " + configurationName + ".", ex);
		}
	}

	private byte[] key() {
		if (!configuredKey.matches("[a-fA-F0-9]{64}")) {
			throw new MissingEncryptionKeyException(
					"Secret encryption is not configured. Set " + configurationName + " to a 32-byte hex secret.");
		}
		return HexFormat.of().parseHex(configuredKey);
	}

	public static class MissingEncryptionKeyException extends IllegalStateException {
		public MissingEncryptionKeyException(String message) {
			super(message);
		}
	}
}
