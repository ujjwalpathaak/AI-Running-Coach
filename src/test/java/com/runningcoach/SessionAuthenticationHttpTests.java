package com.runningcoach;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.runningcoach.annotation.RequireSession;
import com.runningcoach.service.GarminService;
import com.runningcoach.service.AuthService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
		properties = "spring.sql.init.mode=never")
@Import(SessionAuthenticationHttpTests.TestEndpoints.class)
class SessionAuthenticationHttpTests {
	@LocalServerPort
	private int port;
	@MockitoBean
	private GarminService service;
	@MockitoBean
	private AuthService auth;

	@Test
	void protectsGarminRequestsButNotHealthOrPreflight() throws Exception {
		HttpClient client = HttpClient.newHttpClient();
		String base = "http://localhost:" + port;
		HttpResponse<String> denied = client.send(HttpRequest.newBuilder(URI.create(base + "/api/garmin/status"))
				.header("Origin", "https://example.test").GET().build(), HttpResponse.BodyHandlers.ofString());
		assertEquals(401, denied.statusCode());
		assertTrue(denied.body().contains("SESSION_REQUIRED"));
		assertEquals("https://example.test", denied.headers().firstValue("Access-Control-Allow-Origin").orElseThrow());
		assertTrue(denied.headers().firstValue("Set-Cookie").orElseThrow().contains("Max-Age=0"));

		HttpResponse<String> preflight = client.send(HttpRequest.newBuilder(URI.create(base + "/api/garmin/connection"))
				.header("Origin", "https://example.test")
				.header("Access-Control-Request-Method", "PUT")
				.method("OPTIONS", HttpRequest.BodyPublishers.noBody()).build(), HttpResponse.BodyHandlers.ofString());
		assertEquals(200, preflight.statusCode());
		assertEquals("true", preflight.headers().firstValue("Access-Control-Allow-Credentials").orElseThrow());

		HttpResponse<String> health = client.send(HttpRequest.newBuilder(URI.create(base + "/api/health"))
				.GET().build(), HttpResponse.BodyHandlers.ofString());
		assertEquals(200, health.statusCode());
	}

	@Test
	void annotationControlsAuthenticationIndependentlyOfPath() throws Exception {
		HttpClient client = HttpClient.newHttpClient();
		String base = "http://localhost:" + port;
		HttpResponse<String> publicResponse = client.send(
				HttpRequest.newBuilder(URI.create(base + "/api/garmin/public-test")).GET().build(),
				HttpResponse.BodyHandlers.ofString());
		assertEquals(200, publicResponse.statusCode());

		HttpResponse<String> protectedResponse = client.send(
				HttpRequest.newBuilder(URI.create(base + "/api/protected-test")).GET().build(),
				HttpResponse.BodyHandlers.ofString());
		assertEquals(401, protectedResponse.statusCode());
		assertTrue(protectedResponse.body().contains("SESSION_REQUIRED"));
	}

	@RestController
	static class TestEndpoints {
		@GetMapping("/api/garmin/public-test")
		String publicEndpoint() {
			return "public";
		}

		@RequireSession
		@GetMapping("/api/protected-test")
		String protectedEndpoint() {
			return "protected";
		}
	}
}
