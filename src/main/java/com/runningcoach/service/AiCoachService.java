package com.runningcoach.service;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.runningcoach.repository.GeminiRepository;
import com.runningcoach.service.AiContextBuilder.Context;
import com.runningcoach.service.GeminiClient.GeminiException;

import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.JsonNode;

@Service
public class AiCoachService {
	private final GeminiRepository connections;
	private final SecretEncryptionService encryption;
	private final GeminiClient client;
	private final AiContextBuilder contexts;
	private final JsonMapper json;
	private final Map<UUID, Instant> connectionAttempts = new ConcurrentHashMap<>();
	private final Map<UUID, Instant> chatRequests = new ConcurrentHashMap<>();

	public AiCoachService(GeminiRepository connections, GeminiClient client, AiContextBuilder contexts,
			JsonMapper json, @Value("${GEMINI_KEY_ENCRYPTION_KEY:}") String key) {
		this.connections = connections;
		this.client = client;
		this.contexts = contexts;
		this.json = json;
		this.encryption = new SecretEncryptionService(key, "GEMINI_KEY_ENCRYPTION_KEY");
	}

	public boolean connected(UUID athleteId) {
		return connections.findKey(athleteId).isPresent();
	}

	public void connect(UUID athleteId, String apiKey) {
		if (apiKey == null || apiKey.isBlank() || apiKey.length() > 4096) {
			throw new InvalidRequestException("Enter a valid Gemini API key.");
		}
		String key = apiKey.trim();
		String encrypted;
		try {
			encrypted = encryption.encrypt(key);
		} catch (IllegalStateException ex) {
			throw new ConfigurationException();
		}
		rateLimit(connectionAttempts, athleteId);
		client.generate(key, "Reply with OK.");
		connections.saveKey(athleteId, encrypted);
	}

	public boolean disconnect(UUID athleteId) {
		return connections.deleteKey(athleteId);
	}

	public ChatResponse chat(UUID athleteId, ChatRequest request) {
		if (request == null || request.consent() == null || !request.consent().isBoolean()
				|| !request.consent().booleanValue()) {
			throw new InvalidRequestException("Consent is required before sending data to Gemini.");
		}
		if (request.question() == null || request.question().isBlank() || request.question().length() > 2000) {
			throw new InvalidRequestException("Enter a question of at most 2,000 characters.");
		}
		List<Turn> history = request.history() == null ? List.of() : request.history();
		if (history.size() > 6 || history.stream().anyMatch(turn -> turn == null || turn.role() == null
				|| !(turn.role().equals("user") || turn.role().equals("assistant"))
				|| turn.text() == null || turn.text().length() > 3000)) {
			throw new InvalidRequestException("Conversation history is too long or invalid.");
		}
		String encrypted = connections.findKey(athleteId)
				.orElseThrow(() -> new InvalidRequestException("Connect Gemini before asking a question."));
		String key;
		try {
			key = encryption.decrypt(encrypted);
		} catch (IllegalArgumentException | IllegalStateException ex) {
			throw new ConfigurationException();
		}
		Context context = contexts.build(athleteId, request);
		String input = json.writeValueAsString(Map.of("question", request.question().trim(),
				"conversation", history, "savedData", context.data()));
		if (input.length() > 80000) {
			throw new InvalidRequestException("The selected context is too large. Try a more focused request or narrower date range.");
		}
		rateLimit(chatRequests, athleteId);
		return new ChatResponse(client.generate(key, input), context.sources());
	}

	private synchronized void rateLimit(Map<UUID, Instant> requestTimes, UUID athleteId) {
		Instant now = Instant.now();
		requestTimes.entrySet().removeIf(entry -> !entry.getValue().isAfter(now.minusSeconds(5)));
		if (requestTimes.containsKey(athleteId)) {
			throw new GeminiException(429, "Please wait a few seconds before another Gemini request.");
		}
		requestTimes.put(athleteId, now);
	}

	public record ChatRequest(String question, String type, String reference, String planId,
			LocalDate startDate, LocalDate endDate, JsonNode consent, List<Turn> history) {}
	public record Turn(String role, String text) {}
	public record ChatResponse(String answer, List<String> sources) {}

	public static class InvalidRequestException extends RuntimeException {
		public InvalidRequestException(String message) {
			super(message);
		}
	}

	public static class ConfigurationException extends RuntimeException {}
}
