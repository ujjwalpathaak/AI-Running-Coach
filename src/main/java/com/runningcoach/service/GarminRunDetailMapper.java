package com.runningcoach.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import tools.jackson.databind.JsonNode;

final class GarminRunDetailMapper {
	private static final Logger log = LoggerFactory.getLogger(GarminRunDetailMapper.class);
	private GarminRunDetailMapper() {}

	static Map<String, Object> map(String id, JsonNode activity, JsonNode details, JsonNode workouts,
			List<FitLapDecoder.Lap> officialLaps, Map<String, String> endpoints) {
		JsonNode summary = activity.path("summaryDTO");
		JsonNode metadata = activity.path("metadataDTO");
		String type = text(activity.path("activityTypeDTO").path("typeKey"));
		if (type == null) type = "unknown";
		String event = text(activity.path("eventTypeDTO").path("typeKey"));
		String name = text(activity.path("activityName"));
		String location = text(activity.path("locationName"));
		String local = text(summary.path("startTimeLocal"));
		String gmt = text(summary.path("startTimeGMT"));
		Object distance = km(summary.path("distance"));
		Double speed = number(summary.path("averageMovingSpeed"));
		if (speed == null) speed = number(summary.path("averageSpeed"));
		Map<String, Object> overview = fields("activityType", type, "eventType", event, "locationName", location,
				"startTimeLocal", local, "startTimeGmt", gmt, "manufacturer", scalar(metadata.path("manufacturer")),
				"lapCount", rounded(metadata.path("lapCount"), 0), "favorite", scalar(metadata.path("favorite")),
				"personalRecord", scalar(metadata.path("personalRecord")));
		Map<String, Object> performance = fields("distanceKm", distance, "durationSec", rounded(summary.path("duration"), 0),
				"movingDurationSec", rounded(summary.path("movingDuration"), 0),
				"elapsedDurationSec", rounded(summary.path("elapsedDuration"), 0), "avgPaceSecPerKm", pace(speed),
				"avgSpeedMps", round(speed, 3), "maxSpeedMps", rounded(summary.path("maxSpeed"), 3),
				"calories", rounded(summary.path("calories"), 0), "bmrCalories", rounded(summary.path("bmrCalories"), 0),
				"steps", rounded(summary.path("steps"), 0), "avgCadence", rounded(summary.path("averageRunCadence"), 1),
				"maxCadence", rounded(summary.path("maxRunCadence"), 1), "strideLengthCm", rounded(summary.path("strideLength"), 1),
				"waterEstimatedMl", rounded(summary.path("waterEstimated"), 0));
		Map<String, Object> heart = fields("average", rounded(summary.path("averageHR"), 0),
				"max", rounded(summary.path("maxHR"), 0), "min", rounded(summary.path("minHR"), 0));
		Map<String, Object> elevation = fields("gainM", rounded(summary.path("elevationGain"), 1),
				"lossM", rounded(summary.path("elevationLoss"), 1), "minM", rounded(summary.path("minElevation"), 1),
				"maxM", rounded(summary.path("maxElevation"), 1), "avgM", rounded(summary.path("avgElevation"), 1),
				"maxVerticalSpeed", rounded(summary.path("maxVerticalSpeed"), 2));
		Map<String, Object> training = fields("label", scalar(summary.path("trainingEffectLabel")),
				"aerobicMessage", scalar(summary.path("aerobicTrainingEffectMessage")),
				"anaerobicMessage", scalar(summary.path("anaerobicTrainingEffectMessage")),
				"moderateIntensityMinutes", rounded(summary.path("moderateIntensityMinutes"), 0),
				"vigorousIntensityMinutes", rounded(summary.path("vigorousIntensityMinutes"), 0),
				"bodyBatteryChange", rounded(summary.path("differenceBodyBattery"), 0));
		MetricResult metrics = metrics(details);
		List<?> laps = officialLaps.isEmpty() ? metrics.laps() : officialLaps;
		String source = !officialLaps.isEmpty() ? "fit" : !metrics.laps().isEmpty() ? "metrics" : "none";
		List<Map<String, Object>> summaries = new ArrayList<>();
		JsonNode splits = activity.path("splitSummaries");
		if (splits.isArray()) for (JsonNode split : splits) {
			Double splitSpeed = number(split.path("averageMovingSpeed"));
			if (splitSpeed == null) splitSpeed = number(split.path("averageSpeed"));
			summaries.add(fields("splitType", text(split.path("splitType")) == null ? "UNKNOWN" : text(split.path("splitType")),
					"count", rounded(split.path("noOfSplits"), 0), "distanceKm", km(split.path("distance")),
					"durationSec", rounded(split.path("duration"), 0), "avgHr", rounded(split.path("averageHR"), 0),
					"maxHr", rounded(split.path("maxHR"), 0), "avgPaceSecPerKm", pace(splitSpeed),
					"avgCadence", rounded(split.path("averageRunCadence"), 1),
					"strideLengthCm", rounded(split.path("strideLength"), 1), "calories", rounded(split.path("calories"), 0)));
		}
		Map<String, Object> result = fields("id", text(activity.path("activityId")) == null ? id : text(activity.path("activityId")),
				"name", name == null ? "Untitled activity" : name, "activityType", type, "eventType", event,
				"locationName", location, "startTimeLocal", local, "startTimeGmt", gmt, "overview", overview,
				"performance", performance, "heartRate", heart, "elevation", elevation, "training", training,
				"laps", laps, "lapsSource", source, "kmSplits", metrics.splits(), "splitSummaries", summaries,
				"workout", workout(workouts), "metadata", fields(
						"uploadedDate", scalar(metadata.path("uploadedDate")), "lastUpdateDate", scalar(metadata.path("lastUpdateDate")),
						"elevationCorrected", scalar(metadata.path("elevationCorrected")),
						"manualActivity", scalar(metadata.path("manualActivity"))),
				"series", metrics.series(), "availableEndpoints", endpoints);
		return result;
	}

	private static Object workout(JsonNode workouts) {
		if (workouts == null || !workouts.isArray() || workouts.isEmpty()) return null;
		JsonNode first = workouts.get(0);
		List<Map<String, Object>> steps = new ArrayList<>();
		if (first.path("steps").isArray()) for (JsonNode step : first.path("steps")) {
			steps.add(fields("type", scalar(step.path("type")), "intensity", scalar(step.path("intensity")),
					"durationType", scalar(step.path("durationType")), "durationValue", rounded(step.path("durationValue"), 2),
					"targetType", scalar(step.path("targetType")), "targetValue", rounded(step.path("targetValue"), 2),
					"description", scalar(step.path("description"))));
		}
		return fields("name", scalar(first.path("workoutName")), "phrase", scalar(first.path("workoutPhrase")),
				"sport", scalar(first.path("sport")), "steps", steps);
	}

	private record Point(double distance, double duration, Double hr, Double cadence) {}
	private record MetricResult(Map<String, Object> series, List<Map<String, Object>> splits, List<Map<String, Object>> laps) {}

	private static MetricResult metrics(JsonNode details) {
		List<Map<String, Object>> descriptors = new ArrayList<>();
		Map<String, Integer> columns = new HashMap<>();
		List<Double> heart = new ArrayList<>(), speed = new ArrayList<>(), cadence = new ArrayList<>();
		List<Point> points = new ArrayList<>();
		JsonNode descriptorNodes = details == null ? null : details.path("metricDescriptors");
		JsonNode samples = details == null ? null : details.path("activityDetailMetrics");
		if (descriptorNodes != null && descriptorNodes.isArray()) {
			for (int i = 0; i < descriptorNodes.size(); i++) {
				JsonNode descriptor = descriptorNodes.get(i);
				String key = text(descriptor.path("key"));
				if (key == null) key = "unknown";
				columns.put(key, descriptor.path("metricsIndex").asInt(i));
				descriptors.add(fields("key", key, "unit", text(descriptor.path("unit").path("key"))));
			}
		}
		if (samples != null && samples.isArray()) for (JsonNode sample : samples) {
			JsonNode values = sample.isArray() ? sample : sample.path("metrics");
			Double hr = metric(values, columns.get("directHeartRate"));
			Double sp = metric(values, columns.get("directSpeed"));
			Double cad = metric(values, columns.get("directRunCadence"));
			if (hr != null) heart.add(hr);
			if (sp != null) speed.add(sp);
			if (cad != null) cadence.add(cad);
			Double d = metric(values, columns.get("sumDistance"));
			Double t = metric(values, columns.get("sumDuration"));
			if (t == null) t = metric(values, columns.get("sumElapsedDuration"));
			if (d != null && t != null && (points.isEmpty()
					|| (d >= points.getLast().distance() && t >= points.getLast().duration()))) {
				points.add(new Point(d, t, hr, cad));
			}
		}
		List<Map<String, Object>> splits = new ArrayList<>(), laps = new ArrayList<>();
		if (points.size() >= 2) {
			int previous = 0;
			int full = (int) Math.floor(points.getLast().distance() / 1000);
			if (full > 10000) {
				log.warn("Garmin activity distance is too large to derive splits");
				return new MetricResult(fields("descriptors", descriptors, "sampleCount", samples.size(),
						"heartRate", heart, "speedMps", speed, "cadence", cadence), splits, laps);
			}
			for (int km = 1; km <= full; km++) {
				int at = previous;
				while (at < points.size() - 1 && points.get(at).distance() < km * 1000.0) at++;
				addSplit(splits, laps, points, previous, at, 1, km + " km");
				previous = at;
			}
			double remaining = points.getLast().distance() - full * 1000.0;
			if (remaining > 50) {
				double km = round(remaining / 1000, 2);
				addSplit(splits, laps, points, previous, points.size() - 1, km,
						String.format(java.util.Locale.ROOT, "%.2f km (final)", km));
			}
		}
		return new MetricResult(fields("descriptors", descriptors, "sampleCount", samples != null && samples.isArray() ? samples.size() : 0,
				"heartRate", heart, "speedMps", speed, "cadence", cadence), splits, laps);
	}

	private static void addSplit(List<Map<String, Object>> splits, List<Map<String, Object>> laps,
			List<Point> points, int from, int to, double km, String label) {
		long seconds = Math.max(0, Math.round(points.get(to).duration() - points.get(from).duration()));
		Double hr = average(points, from, to, true), cadence = average(points, from, to, false);
		Long pace = km > 0 && seconds > 0 ? Math.round(seconds / km) : null;
		int index = splits.size() + 1;
		splits.add(fields("index", index, "label", label, "distanceKm", km, "durationSec", seconds,
				"avgPaceSecPerKm", pace, "avgHr", hr, "avgCadence", cadence));
		laps.add(fields("index", index, "distanceKm", km, "durationSec", seconds, "movingDurationSec", seconds,
				"avgPaceSecPerKm", pace, "avgHr", hr, "maxHr", null, "avgCadence", cadence,
				"elevationGainM", null, "elevationLossM", null, "calories", null, "startTime", null,
				"intensity", null, "trigger", "distance"));
	}

	private static Double average(List<Point> points, int from, int to, boolean heart) {
		double sum = 0;
		int count = 0;
		for (int i = from; i <= to; i++) {
			Double value = heart ? points.get(i).hr() : points.get(i).cadence();
			if (value != null) { sum += value; count++; }
		}
		return count == 0 ? null : round(sum / count, heart ? 0 : 1);
	}

	private static Double metric(JsonNode values, Integer index) {
		return index == null || index < 0 || !values.isArray() || index >= values.size() ? null : number(values.get(index));
	}
	private static Object km(JsonNode value) {
		Double n = number(value);
		return n == null || n <= 0 ? null : round(n / 1000, 2);
	}
	private static Long pace(Double speed) { return speed == null || speed <= 0 ? null : Math.round(1000 / speed); }
	private static Double rounded(JsonNode node, int digits) { return round(number(node), digits); }
	private static Double round(Double n, int digits) {
		if (n == null) return null;
		double factor = Math.pow(10, digits);
		return Math.round(n * factor) / factor;
	}
	private static Double number(JsonNode node) {
		if (node == null || !node.isNumber()) return null;
		double value = node.asDouble();
		return Double.isFinite(value) ? value : null;
	}
	private static String text(JsonNode node) {
		if (node == null || node.isNull() || node.isMissingNode()) return null;
		return node.isTextual() ? node.asText() : node.isNumber() ? node.numberValue().toString() : null;
	}
	private static Object scalar(JsonNode node) {
		if (node == null || node.isNull() || node.isMissingNode()) return null;
		if (node.isBoolean()) return node.asBoolean();
		if (node.isNumber()) return node.numberValue();
		return node.isTextual() ? node.asText() : null;
	}
	private static Map<String, Object> fields(Object... pairs) {
		Map<String, Object> map = new LinkedHashMap<>();
		for (int i = 0; i < pairs.length; i += 2) map.put((String) pairs[i], pairs[i + 1]);
		return map;
	}
}
