package com.runningcoach;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;

@RestController
class HealthController {
	private final RestClient legacyApi;

	HealthController(RestClient legacyApi) {
		this.legacyApi = legacyApi;
	}

	@GetMapping("/api/health")
	Health health() {
		Health health;
		try {
			health = legacyApi.get().uri("/api/health").retrieve().body(Health.class);
		} catch (RestClientException ex) {
			throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Node.js health is unavailable", ex);
		}

		if (health == null || !Boolean.TRUE.equals(health.ok()) || health.service() == null
				|| !("redis".equals(health.cache()) || "memory".equals(health.cache()))
				|| health.engine() == null || health.engine().planStrategy() == null
				|| health.googleAuthConfigured() == null) {
			throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Node.js health response is invalid");
		}
		return health;
	}

	record Health(Boolean ok, String service, String cache, Engine engine, Boolean googleAuthConfigured) {}

	record Engine(String planStrategy) {}
}

@Configuration(proxyBeanMethods = false)
class LegacyApiConfiguration {
	@Bean
	RestClient legacyApi(@Value("${legacy.api.base-url:http://localhost:4000}") String baseUrl) {
		SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
		requestFactory.setConnectTimeout(Duration.ofSeconds(2));
		requestFactory.setReadTimeout(Duration.ofSeconds(2));
		return RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build();
	}
}
