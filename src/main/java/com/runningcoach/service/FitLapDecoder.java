package com.runningcoach.service;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import com.meistermeier.fitfile4j.FitFile;
import com.meistermeier.fitfile4j.names.FieldName;
import com.meistermeier.fitfile4j.names.MESG_NUM;

final class FitLapDecoder {
	private static final int MAX_BYTES = 20 * 1024 * 1024;
	private static final int[] CRC_TABLE = {
			0x0000, 0xCC01, 0xD801, 0x1400, 0xF001, 0x3C00, 0x2800, 0xE401,
			0xA001, 0x6C00, 0x7800, 0xB401, 0x5000, 0x9C01, 0x8801, 0x4400
	};

	record Lap(int index, double distanceKm, long durationSec, Long movingDurationSec,
			Long avgPaceSecPerKm, Double avgHr, Double maxHr, Double avgCadence,
			Double elevationGainM, Double elevationLossM, Double calories,
			String startTime, String intensity, String trigger) {}

	static List<Lap> decode(byte[] download) throws IOException {
		byte[] fit = extract(download);
		validate(fit);
		FitFile file;
		try {
			// The parser uses a shared mutable reader cache.
			synchronized (FitLapDecoder.class) {
				file = FitFile.from(new ByteArrayInputStream(fit));
			}
		} catch (RuntimeException ex) {
			throw new IOException("Could not parse Garmin FIT file.", ex);
		}
		List<Lap> result = new ArrayList<>();
		for (FitFile.Message message : file.messages(MESG_NUM._LAP)) {
			Double distance = value(message, FieldName.TOTAL_DISTANCE_19, 100000);
			Double elapsed = value(message, FieldName.TOTAL_ELAPSED_TIME_19, 1000);
			Double moving = value(message, FieldName.TOTAL_TIMER_TIME_19, 1000);
			double km = distance == null ? 0 : round(distance, 2);
			long seconds = Math.round(elapsed != null ? elapsed : moving != null ? moving : 0);
			if (km < 0.05 && seconds < 20) continue;
			Double speed = value(message, FieldName.ENHANCED_AVG_SPEED_19, 1000);
			if (speed == null) speed = value(message, FieldName.AVG_SPEED_19, 1000);
			Long pace = speed != null && speed > 0 ? Math.round(1000 / speed)
					: km > 0 && seconds > 0 ? Math.round(seconds / km) : null;
			Double start = value(message, FieldName.START_TIME_19, 1);
			result.add(new Lap(result.size() + 1, km, seconds,
					moving == null ? null : Math.round(moving), pace,
					value(message, FieldName.AVG_HEART_RATE_19, 1),
					value(message, FieldName.MAX_HEART_RATE_19, 1),
					value(message, FieldName.AVG_CADENCE_19, 1),
					value(message, FieldName.TOTAL_ASCENT_19, 1),
					value(message, FieldName.TOTAL_DESCENT_19, 1),
					value(message, FieldName.TOTAL_CALORIES_19, 1),
					start == null ? null : Instant.ofEpochSecond(start.longValue() + 631065600L).toString(),
					null, null));
		}
		return result;
	}

	private static Double value(FitFile.Message message, FieldName field, double scale) {
		return message.getEntryByFieldDefinitionNumber(field.getFieldNumber())
				.map(FitFile.Entry::value)
				.filter(Number.class::isInstance)
				.map(Number.class::cast)
				.map(number -> number.doubleValue() / scale)
				.orElse(null);
	}

	private static double round(double value, int digits) {
		double factor = Math.pow(10, digits);
		return Math.round(value * factor) / factor;
	}

	private static byte[] extract(byte[] bytes) throws IOException {
		if (bytes.length > MAX_BYTES) throw new IOException("Garmin FIT download is too large.");
		if (bytes.length < 2 || bytes[0] != 'P' || bytes[1] != 'K') return bytes;
		try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(bytes))) {
			ZipEntry entry;
			while ((entry = zip.getNextEntry()) != null) {
				if (!entry.isDirectory() && entry.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".fit")) {
					byte[] fit = zip.readNBytes(MAX_BYTES + 1);
					if (fit.length > MAX_BYTES) throw new IOException("Garmin FIT file is too large.");
					return fit;
				}
			}
		}
		throw new IOException("Garmin archive does not contain a FIT file.");
	}

	private static void validate(byte[] fit) throws IOException {
		if (fit.length < 14) throw new IOException("Garmin FIT file is truncated.");
		int header = Byte.toUnsignedInt(fit[0]);
		if ((header != 12 && header != 14) || fit[8] != '.' || fit[9] != 'F' || fit[10] != 'I' || fit[11] != 'T') {
			throw new IOException("Garmin FIT header is invalid.");
		}
		long dataSize = (fit[4] & 255L) | ((fit[5] & 255L) << 8) | ((fit[6] & 255L) << 16)
				| ((fit[7] & 255L) << 24);
		if (header + dataSize + 2 != fit.length) throw new IOException("Garmin FIT length is invalid.");
		if (header == 14 && (fit[12] != 0 || fit[13] != 0) && crc(fit, 0, 14) != 0) {
			throw new IOException("Garmin FIT header checksum is invalid.");
		}
		if (crc(fit, 0, fit.length) != 0) throw new IOException("Garmin FIT checksum is invalid.");
	}

	private static int crc(byte[] bytes, int offset, int length) {
		int crc = 0;
		for (int i = offset; i < offset + length; i++) {
			int value = Byte.toUnsignedInt(bytes[i]);
			crc = (crc >>> 4) ^ CRC_TABLE[crc & 0xF] ^ CRC_TABLE[value & 0xF];
			crc = (crc >>> 4) ^ CRC_TABLE[crc & 0xF] ^ CRC_TABLE[(value >>> 4) & 0xF];
		}
		return crc;
	}
}
