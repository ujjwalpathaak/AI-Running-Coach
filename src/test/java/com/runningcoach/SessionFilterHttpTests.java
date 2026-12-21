package com.runningcoach;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import com.runningcoach.service.GarminService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SessionFilterHttpTests {
	@LocalServerPort
	private int port;
	@MockitoBean
	private GarminService service;

	@Test
	void filtersGarminRequestsButNotHealthOrPreflight() throws Exception {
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
}
