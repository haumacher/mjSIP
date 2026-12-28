/*
 * Copyright (c) 2026 Bernhard Haumacher et al. All Rights Reserved.
 */
package org.mjsip.rtp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.net.BindException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mjsip.media.AudioStreamer;
import org.mjsip.media.FlowSpec;
import org.mjsip.media.MediaSpec;
import org.mjsip.media.StreamerOptions;
import org.mjsip.media.rx.AudioFileReceiver;
import org.mjsip.media.tx.ToneTransmitter;

/**
 * Test for encrypting the audio and control packets of an {@link AudioStreamer}.
 */
class TestSrtpAudioStreamer {

	private static final int SENDER = 53000;

	private static final int RELAY = 53010;

	private static final int RECEIVER = 53020;

	private static final int HEADER = 12;

	private static final int PAYLOAD = 160;

	/** All packets on the wire are encrypted, and the audio arrives at the receiver unchanged. */
	@Test
	void testEncryptedAudio(@TempDir Path dir) throws Exception {
		Path file = dir.resolve("received.wav");
		SrtpKey senderKey = SrtpKey.generate(SrtpKey.Suite.AES_CM_128_HMAC_SHA1_80);
		SrtpKey receiverKey = SrtpKey.generate(SrtpKey.Suite.AES_CM_128_HMAC_SHA1_80);
		StreamerOptions options = StreamerOptions.builder().setRtp(true).build();

		ExecutorService executor = Executors.newCachedThreadPool();
		try (Relay rtp = new Relay(executor, RELAY, RECEIVER); Relay rtcp = new Relay(executor, RELAY + 1, RECEIVER + 1)) {
			AudioStreamer receiver = new AudioStreamer(executor,
				flow(RECEIVER, RELAY, FlowSpec.Direction.RECV_ONLY, new SrtpSession(receiverKey, senderKey)), null,
				new AudioFileReceiver(file.toString()), options);
			AudioStreamer sender = new AudioStreamer(executor,
				flow(SENDER, RELAY, FlowSpec.Direction.SEND_ONLY, new SrtpSession(senderKey, receiverKey)),
				new ToneTransmitter(), null, options);
			receiver.start();
			sender.start();
			Thread.sleep(500);
			sender.halt();
			receiver.halt();

			// The recording is completed asynchronously, after the receiver has been stopped.
			rtp.close();
			rtcp.close();
			executor.shutdown();
			assertTrue(executor.awaitTermination(30, TimeUnit.SECONDS));

			SrtpTransform transform = new SrtpTransform(senderKey);
			ByteArrayOutputStream audio = new ByteArrayOutputStream();
			for (byte[] packet : rtp._packets) {
				byte[] decrypted = packet.clone();
				assertEquals(HEADER + PAYLOAD, transform.unprotectRtp(decrypted, 0, decrypted.length));
				assertFalse(Arrays.equals(packet, HEADER, HEADER + PAYLOAD, decrypted, HEADER, HEADER + PAYLOAD));
				audio.write(decrypted, HEADER, PAYLOAD);
			}
			assertTrue(audio.size() >= 10 * PAYLOAD, "Not enough audio: " + audio.size());
			String recorded = new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1);
			assertTrue(recorded.contains(new String(audio.toByteArray(), 0, 10 * PAYLOAD, StandardCharsets.ISO_8859_1)));

			assertFalse(rtcp._packets.isEmpty());
			for (byte[] packet : rtcp._packets) {
				assertTrue(transform.unprotectRtcp(packet, 0, packet.length) > 0);
			}

			// The ports can be used for the next call.
			for (int port : new int[] { SENDER, SENDER + 1, RECEIVER, RECEIVER + 1 }) {
				assertReleased(port);
			}
		} finally {
			executor.shutdownNow();
		}
	}

	/** A socket is released, when the thread receiving from it has noticed that it was closed. */
	private static void assertReleased(int port) throws Exception {
		long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
		while (true) {
			try {
				new DatagramSocket(port).close();
				return;
			} catch (BindException ex) {
				assertTrue(System.nanoTime() < end, "Port not released: " + port);
				Thread.sleep(20);
			}
		}
	}

	private static FlowSpec flow(int local, int remote, FlowSpec.Direction direction, SrtpSession srtp) {
		return new FlowSpec("audio", MediaSpec.getWellKnown(0), local, "127.0.0.1", remote, direction, srtp);
	}

	/** Records all packets on their way to the receiver. */
	private static class Relay implements AutoCloseable {

		final List<byte[]> _packets = new CopyOnWriteArrayList<>();

		private final DatagramSocket _socket;

		Relay(ExecutorService executor, int port, int target) throws Exception {
			InetAddress localhost = InetAddress.getByName("127.0.0.1");
			_socket = new DatagramSocket(port, localhost);
			executor.execute(() -> {
				try {
					while (true) {
						DatagramPacket packet = new DatagramPacket(new byte[2000], 2000);
						_socket.receive(packet);
						_packets.add(Arrays.copyOf(packet.getData(), packet.getLength()));
						packet.setSocketAddress(new InetSocketAddress(localhost, target));
						_socket.send(packet);
					}
				} catch (Exception ex) {
					// Socket was closed.
				}
			});
		}

		@Override
		public void close() {
			_socket.close();
		}
	}

}
