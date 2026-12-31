package com.runningcoach.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import com.runningcoach.service.GeminiClient.GeminiException;

class GeminiClientTests {
	@Test
	void sendsAuthenticatedRequestWithSeparateInstructionsAndHandlesQuota() throws Exception {
		HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		AtomicReference<String> requestBody = new AtomicReference<>();
		AtomicReference<String> apiKey = new AtomicReference<>();
		AtomicReference<String> path = new AtomicReference<>();
		AtomicInteger status = new AtomicInteger(200);
		AtomicInteger calls = new AtomicInteger();
		server.createContext("/", exchange -> {
			calls.incrementAndGet();
			apiKey.set(exchange.getRequestHeaders().getFirst("x-goog-api-key"));
			path.set(exchange.getRequestURI().toString());
			requestBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
			String body = status.get() == 200
					? "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"Test answer\"}],\"role\":\"model\"},\"finishReason\":\"STOP\"}]}"
					: "{\"error\":{\"code\":429,\"message\":\"quota\",\"status\":\"RESOURCE_EXHAUSTED\"}}";
			byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().set("Content-Type", "application/json");
			exchange.sendResponseHeaders(status.get(), bytes.length);
			exchange.getResponseBody().write(bytes);
			exchange.close();
		});
		server.start();
		try {
			GeminiClient client = new GeminiClient("test-model", "http://127.0.0.1:" + server.getAddress().getPort());
			assertEquals("Test answer", client.generate("test-secret", "{\"question\":\"synthetic question\"}"));
			assertEquals("test-secret", apiKey.get());
			assertFalse(path.get().contains("test-secret"));
			assertTrue(requestBody.get().contains("synthetic question"));
			assertTrue(requestBody.get().contains("systemInstruction"));
			assertFalse(requestBody.get().contains("test-secret"));
			status.set(429);
			GeminiException failure = assertThrows(GeminiException.class,
					() -> client.generate("test-secret", "another synthetic question"));
			assertEquals(429, failure.status());
			assertEquals(2, calls.get());
		} finally {
			server.stop(0);
		}
	}
}
