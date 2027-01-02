package com.runningcoach.service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.runningcoach.dto.garmin.GarminRunResponse;
import com.runningcoach.engine.fitnessprofile.RunSample;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
public class GarminApiClient {
	private static final Logger log = LoggerFactory.getLogger(GarminApiClient.class);
	private static final String TOKEN_PATH =
			"/personalapitoken-service/personal-api/personal-api-key/token";
	private static final String ACTIVITIES_PATH = "/activitylist-service/activities/search/activities";
	private static final String DETAILS_PATH = "/activity-service/activity/{id}/details";
	private static final int MAX_DETAIL_BYTES = 20 * 1024 * 1024;
	private static final int PAGE_SIZE = 50;
	private static final DateTimeFormatter TIMESTAMP = new DateTimeFormatterBuilder().appendInstant(3).toFormatter();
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

	record DetailResponse(int status, JsonNode body) {}

	DetailResponse getDetailJson(String token, String path, String id) {
		try {
			return client.get().uri(path, id).header("Authorization", "Bearer " + token)
					.exchange((request, response) -> {
						int status = response.getStatusCode().value();
						if (status < 200 || status >= 300) return new DetailResponse(status, null);
						byte[] bytes = response.getBody().readNBytes(MAX_DETAIL_BYTES + 1);
						if (bytes.length > MAX_DETAIL_BYTES) {
							throw new GarminApiException(502, "Garmin activity response is too large.", null);
						}
						try {
							return new DetailResponse(status, json.readTree(bytes));
						} catch (JacksonException ex) {
							throw new GarminApiException(502, "Garmin activity response is invalid.", ex);
						}
					});
		} catch (RestClientException ex) {
			throw new GarminApiException(502, "Garmin activity request failed.", ex);
		}
	}

	byte[] getFitFile(String token, String id) {
		try {
			return client.get().uri("/download-service/files/activity/{id}", id)
					.header("Authorization", "Bearer " + token)
					.header("Accept", "*/*")
					.exchange((request, response) -> {
						int status = response.getStatusCode().value();
						if (status < 200 || status >= 300) {
							throw new GarminApiException(502, "Garmin FIT download failed (" + status + ").", null);
						}
						byte[] bytes = response.getBody().readNBytes(MAX_DETAIL_BYTES + 1);
						if (bytes.length > MAX_DETAIL_BYTES) {
							throw new GarminApiException(502, "Garmin FIT download is too large.", null);
						}
						return bytes;
					});
		} catch (RestClientException ex) {
			throw new GarminApiException(502, "Garmin FIT download failed.", ex);
		}
	}

	public List<GarminRunResponse> getRuns(String apiKey, LocalDate startDate, LocalDate endDate) {
		String token = requestToken(apiKey);
		List<GarminRunResponse> runs = new ArrayList<>();
		Set<String> pages = new HashSet<>();
		for (int offset = 0; ; offset += PAGE_SIZE) {
			String body;
			try {
				body = client.get()
						.uri(ACTIVITIES_PATH + "?startDate={startDate}&endDate={endDate}"
								+ "&limit={limit}&start={start}&activityType=running",
								startDate, endDate, PAGE_SIZE, offset)
						.header("Authorization", "Bearer " + token).retrieve().body(String.class);
			} catch (RestClientResponseException ex) {
				throw new GarminApiException(502,
						"Garmin activity request failed (" + ex.getStatusCode().value() + ").", ex);
			} catch (RestClientException ex) {
				throw new GarminApiException(502, "Garmin activity request failed: " + ex.getClass().getSimpleName(), ex);
			}
			JsonNode activities;
			try {
				activities = body == null ? null : json.readTree(body);
			} catch (JacksonException | IllegalArgumentException ex) {
				throw new GarminApiException(502, "Garmin activity response is invalid.", ex);
			}
			if (activities != null && !activities.isArray()) activities = activities.get("activities");
			if (activities == null || !activities.isArray()) {
				throw new GarminApiException(502, "Garmin activity response is invalid.", null);
			}
			if (activities.isEmpty()) break;
			StringBuilder signature = new StringBuilder();
			for (JsonNode activity : activities) {
				String id = activity.isObject() ? text(first(activity, "activityId", "activityIdEncoded")) : null;
				signature.append(id == null ? "" : id).append('\0');
				GarminRunResponse run = mapActivity(activity);
				if (run != null) runs.add(run);
			}
			if (!pages.add(signature.toString())) {
				throw new GarminApiException(502, "Garmin returned a repeated activity page.", null);
			}
			if (activities.size() < PAGE_SIZE) break;
		}
		return runs;
	}

	/** The activity's time series; empty if Garmin has none. */
	public List<RunSample> getSamples(String token, String activityId) {
		String body;
		try {
			body = client.get()
					.uri(DETAILS_PATH + "?maxChartSize=5000&maxPolylineSize=0", activityId)
					.header("Authorization", "Bearer " + token).retrieve().body(String.class);
		} catch (RestClientResponseException ex) {
			throw new GarminApiException(502,
					"Garmin activity details request failed (" + ex.getStatusCode().value() + ").", ex);
		} catch (RestClientException ex) {
			throw new GarminApiException(502,
					"Garmin activity details request failed: " + ex.getClass().getSimpleName(), ex);
		}
		JsonNode details;
		try {
			details = body == null ? null : json.readTree(body);
		} catch (JacksonException ex) {
			throw new GarminApiException(502, "Garmin activity details response is invalid.", ex);
		}
		if (details == null || !details.isObject()) {
			throw new GarminApiException(502, "Garmin activity details response is invalid.", null);
		}
		return mapSamples(details);
	}

	// Each sample is an array of values; the descriptors say which position holds which metric.
	private static List<RunSample> mapSamples(JsonNode details) {
		Map<String, Integer> columns = new HashMap<>();
		JsonNode descriptors = details.path("metricDescriptors");
		JsonNode metrics = details.path("activityDetailMetrics");
		if (!descriptors.isArray() || !metrics.isArray()) {
			throw new GarminApiException(502, "Garmin activity details response is invalid.", null);
		}
		for (int i = 0; i < descriptors.size(); i++) {
			JsonNode descriptor = descriptors.get(i);
			columns.put(text(descriptor.get("key")), descriptor.path("metricsIndex").asInt(i));
		}
		if (!metrics.isEmpty() && (!columns.containsKey("sumDistance")
				|| (!columns.containsKey("sumDuration") && !columns.containsKey("sumElapsedDuration")))) {
			throw new GarminApiException(502, "Garmin activity details metrics are missing.", null);
		}
		List<RunSample> samples = new ArrayList<>();
		double covered = 0;
		double elapsed = 0;
		for (JsonNode sample : metrics) {
			JsonNode values = sample.isArray() ? sample : sample.path("metrics");
			Double distance = metric(values, columns.get("sumDistance"));
			Double duration = metric(values, columns.get("sumDuration"));
			if (duration == null) duration = metric(values, columns.get("sumElapsedDuration"));
			if (distance == null || duration == null || distance < covered || duration < elapsed) continue;
			covered = distance;
			elapsed = duration;
			Double heartRate = metric(values, columns.get("directHeartRate"));
			samples.add(new RunSample(distance, duration,
					heartRate == null || heartRate <= 0 || heartRate > Short.MAX_VALUE
							? null : (int) Math.round(heartRate)));
		}
		if (!metrics.isEmpty() && samples.isEmpty()) {
			throw new GarminApiException(502, "Garmin activity details contain no valid samples.", null);
		}
		return samples;
	}

	private static Double metric(JsonNode values, Integer column) {
		return column == null ? null : number(values.get(column));
	}

	private GarminRunResponse mapActivity(JsonNode raw) {
		if (!raw.isObject()) {
			log.warn("Skipping invalid Garmin activity");
			return null;
		}
		JsonNode typeNode = raw.get("activityType");
		String type = text(typeNode != null && typeNode.isObject() ? typeNode.get("typeKey") : typeNode);
		if (type == null || type.isBlank()) {
			log.warn("Skipping Garmin activity with missing activity type");
			return null;
		}
		if (!isSupportedRunType(type)) return null;
		String name = text(raw.get("activityName"));
		if (name == null) name = "Untitled activity";

		String id = text(first(raw, "activityId", "activityIdEncoded"));
		Double meters = number(first(raw, "distance", "distanceInMeters"));
		Double seconds = number(first(raw, "duration", "elapsedDuration"));
		Double heartRate = number(first(raw, "averageHR", "avgHR"));
		Instant start = parseTime(text(raw.get("startTimeGMT")), true);
		if (start == null) start = parseTime(text(raw.get("beginTimestamp")), false);
		if (start == null) start = parseTime(text(raw.get("startTimeLocal")), false);
		double km = meters == null ? 0 : Math.round(meters / 10) / 100.0;
		long duration = seconds == null ? 0 : Math.round(seconds);
		if (id == null || id.isBlank() || km <= 0 || km >= 100000
				|| duration <= 0 || duration > Integer.MAX_VALUE) {
			log.warn("Skipping Garmin activity with missing or invalid required fields");
			return null;
		}
		if (start == null && text(raw.get("startTimeLocal")) != null) {
			throw new GarminTimestampException();
		}
		if (start == null) {
			log.warn("Skipping Garmin activity with missing or invalid required fields");
			return null;
		}
		long pace = Math.round(duration / km);
		long roundedHr = heartRate == null ? 0 : Math.round(heartRate);
		Integer avgHr = roundedHr <= 0 || roundedHr > Short.MAX_VALUE ? null : (int) roundedHr;
		return new GarminRunResponse(id, name, TIMESTAMP.format(start), km, (int) duration,
				pace > 0 && pace <= 999999 ? (double) pace : null, avgHr, type);
	}

	static boolean isSupportedRunType(String type) {
		if (type == null) return false;
		return switch (type.trim().toLowerCase(Locale.ROOT)) {
			case "running", "treadmill", "treadmill_running", "indoor_running" -> true;
			default -> false;
		};
	}

	private static JsonNode first(JsonNode raw, String... names) {
		for (String name : names) {
			if (raw.hasNonNull(name)) return raw.get(name);
		}
		return null;
	}

	private static String text(JsonNode node) {
		if (node == null || node.isNull()) return null;
		if (node.isTextual()) return node.stringValue();
		if (node.isNumber()) return node.numberValue().toString();
		return null;
	}

	private static Double number(JsonNode node) {
		String value = text(node);
		if (value == null) return null;
		try {
			double number = Double.parseDouble(value);
			return Double.isFinite(number) ? number : null;
		} catch (NumberFormatException ex) {
			return null;
		}
	}

	private static Instant parseTime(String value, boolean assumeUtc) {
		if (value == null) return null;
		String normalized = value.replace(' ', 'T');
		try {
			return Instant.parse(normalized);
		} catch (DateTimeParseException ex) {
			try {
				return OffsetDateTime.parse(normalized).toInstant();
			} catch (DateTimeParseException ignored) {
				if (!assumeUtc) return null;
				try {
					return LocalDateTime.parse(normalized).toInstant(ZoneOffset.UTC);
				} catch (DateTimeParseException invalid) {
					return null;
				}
			}
		}
	}

	public static class GarminTimestampException extends GarminApiException {
		public GarminTimestampException() {
			super(502, "A Garmin activity has no usable UTC timestamp.", null);
		}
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
