package com.runningcoach.service;

import java.time.LocalDate;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import com.runningcoach.dto.garmin.GarminRunResponse;
import com.runningcoach.engine.fitnessprofile.RunSample;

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
	void fetchesActivityDetailWithBearerToken() {
		server.expect(requestTo("http://localhost/activity-service/activity/42"))
				.andExpect(header("Authorization", "Bearer token"))
				.andRespond(withSuccess("{\"activityName\":\"Run\"}", MediaType.APPLICATION_JSON));
		var response = client.getDetailJson("token", "/activity-service/activity/{id}", "42");
		assertEquals(200, response.status());
		assertEquals("Run", response.body().path("activityName").asText());
		server.verify();
	}

	@Test
	void preservesMissingActivityStatus() {
		server.expect(requestTo("http://localhost/activity-service/activity/42"))
				.andRespond(withStatus(HttpStatus.NOT_FOUND));
		assertEquals(404, client.getDetailJson("token", "/activity-service/activity/{id}", "42").status());
		server.verify();
	}

	@Test
	void downloadsFitBytesWithBearerToken() throws Exception {
		byte[] fit = FitLapDecoderTests.fixture();
		server.expect(requestTo("http://localhost/download-service/files/activity/42"))
				.andExpect(header("Authorization", "Bearer token"))
				.andRespond(withSuccess(fit, MediaType.APPLICATION_OCTET_STREAM));
		assertEquals(1, FitLapDecoder.decode(client.getFitFile("token", "42")).size());
		server.verify();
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

	@Test
	void fetchesAllPagesAndMapsRunningActivities() {
		server.expect(requestTo(TOKEN_URL)).andRespond(withSuccess("token", MediaType.TEXT_PLAIN));
		String firstPage = IntStream.range(0, 50)
				.mapToObj(id -> activity(id, "running", 5000, 1800))
				.collect(java.util.stream.Collectors.joining(",", "[", "]"));
		server.expect(requestTo("http://localhost/activitylist-service/activities/search/activities"
				+ "?startDate=2026-01-01&endDate=2026-01-02&limit=50&start=0&activityType=running"))
				.andExpect(header("Authorization", "Bearer token"))
				.andRespond(withSuccess(firstPage, MediaType.APPLICATION_JSON));
		server.expect(requestTo("http://localhost/activitylist-service/activities/search/activities"
				+ "?startDate=2026-01-01&endDate=2026-01-02&limit=50&start=50&activityType=running"))
				.andRespond(withSuccess("{\"activities\":[" + activity(51, "cycling", 10000, 2000)
						+ "," + activity(52, "treadmill_running", 10000, 3600) + "]}", MediaType.APPLICATION_JSON));
		List<GarminRunResponse> runs = client.getRuns("key", LocalDate.parse("2026-01-01"), LocalDate.parse("2026-01-02"));
		assertEquals(51, runs.size());
		GarminRunResponse run = runs.getLast();
		assertEquals("52", run.id);
		assertEquals("2026-01-01T10:00:00.000Z", run.startTime);
		assertEquals(10, run.distanceKm);
		assertEquals(360.0, run.avgPaceSecPerKm);
		assertEquals(145, run.avgHr);
		server.verify();
	}

	@Test
	void rejectsRepeatedPagesInsteadOfLoopingForever() {
		server.expect(requestTo(TOKEN_URL)).andRespond(withSuccess("token", MediaType.TEXT_PLAIN));
		String page = IntStream.range(0, 50).mapToObj(id -> activity(id, "running", 5000, 1800))
				.collect(java.util.stream.Collectors.joining(",", "[", "]"));
		server.expect(requestTo("http://localhost/activitylist-service/activities/search/activities"
				+ "?startDate=2026-01-01&endDate=2026-01-02&limit=50&start=0&activityType=running"))
				.andRespond(withSuccess(page, MediaType.APPLICATION_JSON));
		server.expect(requestTo("http://localhost/activitylist-service/activities/search/activities"
				+ "?startDate=2026-01-01&endDate=2026-01-02&limit=50&start=50&activityType=running"))
				.andRespond(withSuccess(page.replace("Workout", "Updated workout"), MediaType.APPLICATION_JSON));
		assertThrows(GarminApiClient.GarminApiException.class,
				() -> client.getRuns("key", LocalDate.parse("2026-01-01"), LocalDate.parse("2026-01-02")));
		server.verify();
	}

	@Test
	void skipsMalformedRunsWithoutInventingData() {
		server.expect(requestTo(TOKEN_URL)).andRespond(withSuccess("token", MediaType.TEXT_PLAIN));
		server.expect(requestTo("http://localhost/activitylist-service/activities/search/activities"
				+ "?startDate=2026-01-01&endDate=2026-01-02&limit=50&start=0&activityType=running"))
				.andRespond(withSuccess("[{\"activityType\":\"running\",\"distance\":5000,\"duration\":1800},"
						+ activity(2, "running", 5000, 1800) + "]", MediaType.APPLICATION_JSON));
		List<GarminRunResponse> runs = client.getRuns("key", LocalDate.parse("2026-01-01"), LocalDate.parse("2026-01-02"));
		assertEquals(1, runs.size());
		assertEquals("2", runs.getFirst().id);
	}

	@Test
	void onlyKeepsRunningAndTreadmillTypesEvenWhenNamesSuggestRunning() {
		server.expect(requestTo(TOKEN_URL)).andRespond(withSuccess("token", MediaType.TEXT_PLAIN));
		String body = "[" + activity(1, "running", 5000, 1800)
				+ "," + activity(2, "treadmill_running", 5000, 1800)
				+ "," + activity(3, "indoor_running", 5000, 1800)
				+ "," + activity(4, "treadmill", 5000, 1800)
				+ "," + activity(5, "trail_running", 5000, 1800)
				+ "," + activity(6, "cycling", 5000, 1800).replace("Workout", "Run training")
				+ "," + activity(7, "unknown", 5000, 1800)
				+ ",{\"activityName\":\"Run\",\"distance\":5000,\"duration\":1800}]";
		server.expect(requestTo("http://localhost/activitylist-service/activities/search/activities"
				+ "?startDate=2026-01-01&endDate=2026-01-02&limit=50&start=0&activityType=running"))
				.andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
		List<GarminRunResponse> runs = client.getRuns("key", LocalDate.parse("2026-01-01"), LocalDate.parse("2026-01-02"));
		assertEquals(List.of("1", "2", "3", "4"), runs.stream().map(run -> run.id).toList());
		server.verify();
	}

	@Test
	void convertsOffsetTimesAndAcceptsNaiveGmtTimes() {
		server.expect(requestTo(TOKEN_URL)).andRespond(withSuccess("token", MediaType.TEXT_PLAIN));
		String gmt = activity(1, "running", 5000, 1800)
				.replace("\"2026-01-01T10:00:00Z\"", "\"2026-01-02 00:30:00\"");
		String offset = activity(2, "running", 5000, 1800)
				.replace("\"startTimeGMT\":\"2026-01-01T10:00:00Z\"",
						"\"startTimeLocal\":\"2026-01-02T00:30:00+05:30\"");
		String fallback = activity(3, "running", 5000, 1800)
				.replace("\"startTimeGMT\":\"2026-01-01T10:00:00Z\"",
						"\"startTimeLocal\":\"2026-01-02 00:30:00\",\"beginTimestamp\":\"2026-01-01T19:00:00Z\"");
		server.expect(requestTo("http://localhost/activitylist-service/activities/search/activities"
				+ "?startDate=2026-01-01&endDate=2026-01-02&limit=50&start=0&activityType=running"))
				.andRespond(withSuccess("[" + gmt + "," + offset + "," + fallback + "]", MediaType.APPLICATION_JSON));
		List<GarminRunResponse> runs = client.getRuns("key", LocalDate.parse("2026-01-01"), LocalDate.parse("2026-01-02"));
		assertEquals(List.of("2026-01-02T00:30:00.000Z", "2026-01-01T19:00:00.000Z",
				"2026-01-01T19:00:00.000Z"), runs.stream().map(run -> run.startTime).toList());
	}

	@Test
	void reportsLocalTimeWithoutOffsetInsteadOfGuessingUtc() {
		server.expect(requestTo(TOKEN_URL)).andRespond(withSuccess("token", MediaType.TEXT_PLAIN));
		String local = activity(1, "running", 5000, 1800)
				.replace("\"startTimeGMT\":\"2026-01-01T10:00:00Z\"",
						"\"startTimeLocal\":\"2026-01-02 00:30:00\"");
		server.expect(requestTo("http://localhost/activitylist-service/activities/search/activities"
				+ "?startDate=2026-01-01&endDate=2026-01-02&limit=50&start=0&activityType=running"))
				.andRespond(withSuccess("[" + local + "]", MediaType.APPLICATION_JSON));
		assertThrows(GarminApiClient.GarminTimestampException.class,
				() -> client.getRuns("key", LocalDate.parse("2026-01-01"), LocalDate.parse("2026-01-02")));
	}

	@Test
	void readsSamplesUsingTheMetricDescriptors() {
		String url = "http://localhost/activity-service/activity/42/details?maxChartSize=5000&maxPolylineSize=0";
		String body = """
				{"metricDescriptors":[{"metricsIndex":2,"key":"sumDistance"},{"metricsIndex":0,"key":"directHeartRate"},
				{"metricsIndex":1,"key":"sumDuration"}],"activityDetailMetrics":[
				{"metrics":[140.4,5,20]},[null,9,40],{"metrics":[150,10,null]},{"metrics":[null,11,45]}]}
				""";
		server.expect(requestTo(url)).andExpect(header("Authorization", "Bearer token"))
				.andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
		assertEquals(List.of(new RunSample(20, 5, 140), new RunSample(40, 9, null), new RunSample(45, 11, null)),
				client.getSamples("token", "42"));
		server.verify();
	}

	@Test
	void rejectsMissingOrUnavailableDetails() {
		String url = "http://localhost/activity-service/activity/42/details?maxChartSize=5000&maxPolylineSize=0";
		server.expect(requestTo(url)).andRespond(withStatus(HttpStatus.NOT_FOUND));
		server.expect(requestTo(url)).andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));
		server.expect(requestTo(url)).andRespond(withSuccess("""
				{"metricDescriptors":[{"key":"sumDistance"},{"key":"sumDuration"}],
				 "activityDetailMetrics":[{"metrics":[null,null]}]}
				""", MediaType.APPLICATION_JSON));
		assertThrows(GarminApiClient.GarminApiException.class, () -> client.getSamples("token", "42"));
		assertThrows(GarminApiClient.GarminApiException.class, () -> client.getSamples("token", "42"));
		assertThrows(GarminApiClient.GarminApiException.class, () -> client.getSamples("token", "42"));
		server.verify();
	}

	private static String activity(int id, String type, int distance, int duration) {
		return "{\"activityId\":" + id + ",\"activityName\":\"Workout\",\"activityType\":{\"typeKey\":\""
				+ type + "\"},\"startTimeGMT\":\"2026-01-01T10:00:00Z\",\"distance\":" + distance
				+ ",\"duration\":" + duration + ",\"averageHR\":145}";
	}
}
