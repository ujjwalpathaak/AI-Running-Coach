package com.runningcoach.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class GarminApiClientTests {
	private static final String TOKEN_URL = "http://localhost/personalapitoken-service/personal-api/personal-api-key/token";
	private GarminApiClient client;
	private MockRestServiceServer server;

	@BeforeEach
	void setup() {
		RestClient.Builder builder = RestClient.builder().baseUrl("http://localhost");
		server = MockRestServiceServer.bindTo(builder).build();
		client = new GarminApiClient(builder.build());
	}

	@Test
	void exchangesKeyForJsonToken() {
		server.expect(requestTo(TOKEN_URL))
				.andExpect(method(HttpMethod.POST))
				.andExpect(header("Authorization", "ApiKey example-key"))
				.andRespond(withSuccess("{\"access_token\":\"example-token\"}", MediaType.APPLICATION_JSON));
		assertEquals("example-token", client.requestToken("example-key"));
		server.verify();
	}

	@Test
	void acceptsPlainTextToken() {
		server.expect(requestTo(TOKEN_URL))
				.andRespond(withSuccess("example-token", MediaType.TEXT_PLAIN));
		assertEquals("example-token", client.requestToken("example-key"));
	}

	@Test
	void mapsRejectedKeyToBadRequest() {
		server.expect(requestTo(TOKEN_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
		GarminApiClient.GarminApiException ex =
				assertThrows(GarminApiClient.GarminApiException.class, () -> client.requestToken("bad"));
		assertEquals(400, ex.status());
	}

	@Test
	void rejectsMalformedJsonToken() {
		server.expect(requestTo(TOKEN_URL)).andRespond(withSuccess("{\"missing\":true}", MediaType.APPLICATION_JSON));
		GarminApiClient.GarminApiException ex =
				assertThrows(GarminApiClient.GarminApiException.class, () -> client.requestToken("key"));
		assertEquals(502, ex.status());
	}
}
