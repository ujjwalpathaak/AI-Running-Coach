package com.runningcoach.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;

class FitLapDecoderTests {
	@Test
	void decodesLapFromRawAndZippedFit() throws IOException {
		byte[] fit = fixture();
		var lap = FitLapDecoder.decode(fit).getFirst();
		assertEquals(1.0, lap.distanceKm());
		assertEquals(300, lap.durationSec());
		assertEquals(300, lap.avgPaceSecPerKm());
		assertEquals(145, lap.avgHr());
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (ZipOutputStream zip = new ZipOutputStream(bytes)) {
			zip.putNextEntry(new ZipEntry("activity.fit"));
			zip.write(fit);
			zip.closeEntry();
		}
		assertEquals(lap, FitLapDecoder.decode(bytes.toByteArray()).getFirst());
	}

	@Test
	void rejectsCorruptionAndTruncation() throws IOException {
		byte[] fit = fixture();
		fit[fit.length - 3] ^= 1;
		assertThrows(IOException.class, () -> FitLapDecoder.decode(fit));
		assertThrows(IOException.class, () -> FitLapDecoder.decode(new byte[] { 1, 2 }));
	}

	static byte[] fixture() throws IOException {
		ByteArrayOutputStream data = new ByteArrayOutputStream();
		// Local definition 0: lap message with distance, elapsed time and heart rate.
		data.write(new byte[] { 0x40, 0, 0, 19, 0, 3, 9, 4, (byte) 0x86,
				7, 4, (byte) 0x86, 15, 1, 2 });
		data.write(0);
		writeInt(data, 100000);
		writeInt(data, 300000);
		data.write(145);
		ByteArrayOutputStream fit = new ByteArrayOutputStream();
		fit.write(new byte[] { 12, 0x20, 0, 0 });
		writeInt(fit, data.size());
		fit.write(new byte[] { '.', 'F', 'I', 'T' });
		data.writeTo(fit);
		int crc = crc(fit.toByteArray());
		fit.write(crc & 255);
		fit.write(crc >>> 8);
		return fit.toByteArray();
	}

	private static void writeInt(ByteArrayOutputStream output, int value) {
		for (int shift = 0; shift < 32; shift += 8) output.write((value >>> shift) & 255);
	}

	private static int crc(byte[] data) {
		int crc = 0;
		for (byte value : data) {
			crc ^= Byte.toUnsignedInt(value);
			for (int bit = 0; bit < 8; bit++) crc = (crc & 1) != 0 ? (crc >>> 1) ^ 0xA001 : crc >>> 1;
		}
		return crc;
	}
}
