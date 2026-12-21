package com.runningcoach.service;

import java.time.Duration;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
public class GarminApiClient {
	private static final String TOKEN_PATH =
			"/personalapitoken-service/personal-api/personal-api-key/token";
	private final RestClient client;
	private final JsonMapper json = new JsonMapper();

	@Autowired
	public GarminApiClient(@Value("${garmin.api.base-url:https://personal.connectapi.garmin.com}") String baseUrl) {
		SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
		factory.setConnectTimeout(Duration.ofSeconds(5));
		factory.setReadTimeout(Duration.ofSeconds(15));
		this.client = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
	}

	GarminApiClient(RestClient client) {
		this.client = client;
	}

	public String requestToken(String apiKey) {
		String response;
		try {
			response = client.post().uri(TOKEN_PATH)
					.header("Authorization", "ApiKey " + apiKey)
					.retrieve().body(String.class);
		} catch (RestClientResponseException ex) {
			int status = ex.getStatusCode().value();
			if (status == 401 || status == 403) {
				throw new GarminApiException(400, "Garmin rejected this Personal API key.", ex);
			}
			throw new GarminApiException(502, "Garmin token request failed (" + status + ").", ex);
		} catch (RestClientException ex) {
			throw new GarminApiException(502, "Garmin token request failed.", ex);
		}

		String token = response == null ? "" : response.trim();
		if (token.startsWith("{") || token.startsWith("\"")) {
			try {
				JsonNode parsed = json.readTree(token);
				if (parsed.isTextual()) {
					token = parsed.stringValue();
				} else if (parsed.isObject()) {
					JsonNode value = parsed.hasNonNull("access_token") ? parsed.get("access_token") : parsed.get("accessToken");
					if (value == null || !value.isTextual()) {
						throw new GarminApiException(502, "Garmin token response is invalid.", null);
					}
					token = value.stringValue();
				}
			} catch (JacksonException ex) {
				throw new GarminApiException(502, "Garmin token response is invalid.", ex);
			}
		}
		if (token == null || token.isBlank()) {
			throw new GarminApiException(502, "Garmin token response was empty.", null);
		}
		return token;
	}

	public static class GarminApiException extends RuntimeException {
		private final int status;

		public GarminApiException(int status, String message, Throwable cause) {
			super(message, cause);
			this.status = status;
		}

		public int status() {
			return status;
		}
	}
}
