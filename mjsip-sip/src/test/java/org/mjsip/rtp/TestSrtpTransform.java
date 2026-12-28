/*
 * Copyright (c) 2026 Bernhard Haumacher et al. All Rights Reserved.
 */
package org.mjsip.rtp;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Arrays;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mjsip.rtp.SrtpKey.Suite;

/**
 * Test for {@link SrtpTransform}.
 */
class TestSrtpTransform {

	/** The master key of the key derivation test vectors in RFC 3711, appendix B.3. */
	private static final byte[] MASTER = hex("e1f97a0d3e018be0d64fa32c06de4139" + "0ec675ad498afeebb6960b3aabe6");

	private static final SrtpKey KEY = new SrtpKey(Suite.AES_CM_128_HMAC_SHA1_80, MASTER);

	private static final byte[] RTP = hex("800f1234decafbadcafebabe" + "abababababababababababababababab");

	private static final byte[] RTCP = hex("81c8000bcafebabe" + "abababababababababababababababab");

	/** Reference packet of the test suite of libsrtp. */
	@Test
	void testRtpReference() {
		byte[] expected = hex("800f1234decafbadcafebabe" + "4e55dc4ce79978d88ca4d215949d2402" + "b78d6acc99ea179b8dbb");
		assertArrayEquals(expected, new SrtpTransform(KEY).protectRtp(RTP, 0, RTP.length));
		assertRtp(RTP, new SrtpTransform(KEY), expected);
	}

	/** Reference packet of the test suite of libsrtp, which starts counting with one. */
	@Test
	void testRtcpReference() {
		byte[] expected = hex("81c8000bcafebabe" + "7128035be487b9bdbef89041f977a5a8" + "80000001" + "993e08cd54d6c1230798");
		SrtpTransform sender = new SrtpTransform(KEY);
		assertNotNull(sender.protectRtcp(RTCP, 0, RTCP.length));
		assertArrayEquals(expected, sender.protectRtcp(RTCP, 0, RTCP.length));

		SrtpTransform receiver = new SrtpTransform(KEY);
		byte[] data = expected.clone();
		assertEquals(RTCP.length, receiver.unprotectRtcp(data, 0, data.length));
		assertArrayEquals(RTCP, Arrays.copyOf(data, RTCP.length));
		assertEquals(-1, receiver.unprotectRtcp(expected.clone(), 0, expected.length));
	}

	@ParameterizedTest
	@EnumSource(Suite.class)
	void testSequenceNumberOverflow(Suite suite) {
		SrtpKey key = SrtpKey.generate(suite);
		SrtpTransform sender = new SrtpTransform(key);
		SrtpTransform receiver = new SrtpTransform(key);
		// Two overflows with a gap of lost packets.
		for (int n = 30000; n < 3 * 65536; n += n % 1000 == 0 ? 3000 : 7) {
			byte[] packet = rtp(n, 1);
			assertRtp(packet, receiver, sender.protectRtp(packet, 0, packet.length));
		}
	}

	@Test
	void testReorderedAroundOverflow() {
		SrtpTransform sender = new SrtpTransform(KEY);
		SrtpTransform receiver = new SrtpTransform(KEY);
		byte[][] sent = new byte[10][];
		for (int n = 0; n < sent.length; n++) {
			sent[n] = sender.protectRtp(rtp(65530 + n, 1), 0, 172);
		}
		for (int n : new int[] { 1, 0, 3, 7, 2, 5, 9, 4, 6, 8 }) {
			assertRtp(rtp(65530 + n, 1), receiver, sent[n]);
		}
	}

	@Test
	void testRepeatedPacketsIgnored() {
		SrtpTransform sender = new SrtpTransform(KEY);
		SrtpTransform receiver = new SrtpTransform(KEY);
		byte[] first = sender.protectRtp(rtp(100, 1), 0, 172);
		assertRtp(rtp(100, 1), receiver, first);
		assertEquals(-1, receiver.unprotectRtp(first.clone(), 0, first.length));

		for (int n = 101; n < 200; n++) {
			assertRtp(rtp(n, 1), receiver, sender.protectRtp(rtp(n, 1), 0, 172));
		}
		assertEquals(-1, receiver.unprotectRtp(first.clone(), 0, first.length));
	}

	/** Two packets encrypted with the same number would reveal the contents of both. */
	@Test
	void testNumberNotUsedTwice() {
		SrtpTransform sender = new SrtpTransform(KEY);
		assertNotNull(sender.protectRtp(rtp(100, 1), 0, 172));
		assertNull(sender.protectRtp(rtp(100, 1), 0, 172));
		assertNull(sender.protectRtp(rtp(99, 1), 0, 172));
		assertNotNull(sender.protectRtp(rtp(100, 2), 0, 172));
	}

	/** Each single bit is protected, and a rejected packet does not influence the following ones. */
	@Test
	void testManipulation() {
		byte[] packet = new SrtpTransform(KEY).protectRtp(RTP, 0, RTP.length);
		byte[] control = new SrtpTransform(KEY).protectRtcp(RTCP, 0, RTCP.length);
		SrtpTransform receiver = new SrtpTransform(KEY);
		for (int bit = 0; bit < 8 * packet.length; bit++) {
			assertEquals(-1, receiver.unprotectRtp(flip(packet, bit), 0, packet.length));
		}
		for (int bit = 0; bit < 8 * control.length; bit++) {
			assertEquals(-1, receiver.unprotectRtcp(flip(control, bit), 0, control.length));
		}
		assertRtp(RTP, receiver, packet);
		assertEquals(RTCP.length, receiver.unprotectRtcp(control, 0, control.length));
	}

	@Test
	void testInvalidPackets() {
		SrtpTransform transform = new SrtpTransform(KEY);
		for (int length = 0; length < 60; length++) {
			for (int first : new int[] { 0, 0x80, 0x8F, 0x90, 0x9F, 0xFF }) {
				byte[] data = new byte[length];
				Arrays.fill(data, (byte) 0xFF);
				if (length > 0) {
					data[0] = (byte) first;
				}
				assertEquals(-1, transform.unprotectRtp(data, 0, length));
				assertEquals(-1, transform.unprotectRtcp(data, 0, length));
			}
		}
		assertNull(transform.protectRtp(new byte[11], 0, 11));
		assertNull(transform.protectRtp(new byte[20], 0, 20));
		assertNull(transform.protectRtcp(new byte[7], 0, 7));
	}

	/** Contributing sources and the extension are part of the header, which is not encrypted. */
	@Test
	void testHeaderNotEncrypted() {
		byte[] packet = hex("920f1234decafbadcafebabe" + "0000000100000002" + "bede0001" + "10203040" + "abababab");
		byte[] sent = new SrtpTransform(KEY).protectRtp(packet, 0, packet.length);
		assertArrayEquals(Arrays.copyOf(packet, 28), Arrays.copyOf(sent, 28));
		assertFalse(Arrays.equals(packet, Arrays.copyOf(sent, packet.length)));
		assertRtp(packet, new SrtpTransform(KEY), sent);
	}

	private static void assertRtp(byte[] expected, SrtpTransform receiver, byte[] sent) {
		byte[] buffer = new byte[sent.length + 8];
		System.arraycopy(sent, 0, buffer, 5, sent.length);
		int length = receiver.unprotectRtp(buffer, 5, sent.length);
		assertEquals(expected.length, length);
		assertArrayEquals(expected, Arrays.copyOfRange(buffer, 5, 5 + length));
	}

	private static byte[] rtp(int number, int ssrc) {
		byte[] payload = new byte[160];
		Arrays.fill(payload, (byte) number);
		return new RtpPacket(0, ssrc, number & 0xFFFF, 160L * number, payload, 0, payload.length).getPacketBuffer();
	}

	private static byte[] flip(byte[] data, int bit) {
		byte[] result = data.clone();
		result[bit / 8] ^= 1 << bit % 8;
		return result;
	}

	private static byte[] hex(String source) {
		byte[] result = new byte[source.length() / 2];
		for (int n = 0; n < result.length; n++) {
			result[n] = (byte) Integer.parseInt(source.substring(2 * n, 2 * n + 2), 16);
		}
		return result;
	}

}
