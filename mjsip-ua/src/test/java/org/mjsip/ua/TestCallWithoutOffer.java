/*
 * Copyright (c) 2026 Bernhard Haumacher et al. All Rights Reserved.
 */
package org.mjsip.ua;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.Proxy;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketAddress;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.mjsip.media.FlowSpec;
import org.mjsip.media.MediaDesc;
import org.mjsip.media.MediaSpec;
import org.mjsip.media.MediaStreamer;
import org.mjsip.pool.PortConfig;
import org.mjsip.sdp.SdpMessage;
import org.mjsip.sip.address.NameAddress;
import org.mjsip.sip.message.SipMessage;
import org.mjsip.sip.provider.SipConfig;
import org.mjsip.sip.provider.SipProvider;
import org.mjsip.time.ConfiguredScheduler;
import org.mjsip.time.SchedulerConfig;

/**
 * Test for an outgoing call sending the offer/answer in 2xx/ACK, see {@link UAConfig#getNoOffer()}.
 */
class TestCallWithoutOffer {

	/** Maximum time to wait for a message. */
	private static final int TIMEOUT_MS = 5000;

	private static final String OFFER = "v=0\r\no=- 1 1 IN IP4 127.0.0.1\r\ns=-\r\nc=IN IP4 127.0.0.1\r\nt=0 0\r\n"
		+ "m=audio 4000 RTP/AVP 0\r\na=rtpmap:0 PCMU/8000\r\n";

	/** Calling with option "no-offer" failed with a NullPointerException (issue #18). */
	@Test
	void testCallWithoutOffer() throws Exception {
		InetAddress localhost = InetAddress.getByName("127.0.0.1");
		try (DatagramSocket callee = new DatagramSocket(0, localhost)) {
			callee.setSoTimeout(TIMEOUT_MS);

			SipConfig sipConfig = new SipConfig();
			sipConfig.setViaAddrIPv4("127.0.0.1");
			sipConfig.setHostPort(freePort(localhost));
			sipConfig.setTransportProtocols(new String[] { "udp" });
			sipConfig.normalize();

			UAConfig config = new UAConfig();
			config.setSipUser("alice");
			config.setRegister(false);
			config.setNoOffer(true);
			config.normalize(sipConfig);

			BlockingQueue<FlowSpec> flows = new LinkedBlockingQueue<>();
			MediaAgent media = new MediaAgent(
				new MediaDesc[] { new MediaDesc("audio", 0, "RTP/AVP", new MediaSpec[] { MediaSpec.getWellKnown(0) }) },
				(executor, flow) -> {
					flows.add(flow);
					return new NoStreamer();
				});

			SipProvider provider = new SipProvider(sipConfig, new ConfiguredScheduler(new SchedulerConfig()));
			try {
				UserAgent ua = new UserAgent(provider, new PortConfig().createPool(), config, ignore());
				ua.call(NameAddress.parse("sip:bob@127.0.0.1:" + callee.getLocalPort()), media);

				DatagramPacket packet = new DatagramPacket(new byte[8192], 8192);
				SipMessage invite = receive(callee, packet);
				assertTrue(invite.isInvite());
				assertFalse(invite.hasBody());
				assertFalse(invite.hasContentTypeHeader());
				assertEquals(0, invite.getContentLengthHeader().getContentLength());

				accept(callee, packet.getSocketAddress(), invite);

				SipMessage ack = receive(callee, packet);
				while (ack.isInvite()) {
					// Retransmission.
					ack = receive(callee, packet);
				}
				assertTrue(ack.isAck());
				SdpMessage answer = ack.getSdpBody();
				assertNotNull(answer);
				assertEquals("application/sdp", ack.getContentTypeHeader().getContentType());
				assertEquals("127.0.0.1", answer.getConnection().getAddress());

				FlowSpec flow = flows.poll(TIMEOUT_MS, TimeUnit.MILLISECONDS);
				assertNotNull(flow);
				assertEquals(4000, flow.getRemotePort());
				assertEquals(flow.getLocalPort(), answer.getMediaDescriptor("audio").getMediaField().getPort());
				assertNull(flows.poll());
			} finally {
				provider.halt();
			}
		}
	}

	private static SipMessage receive(DatagramSocket socket, DatagramPacket packet) throws IOException {
		packet.setLength(8192);
		socket.receive(packet);
		return new SipMessage(packet.getData(), 0, packet.getLength());
	}

	private static void accept(DatagramSocket socket, SocketAddress caller, SipMessage invite) throws IOException {
		String response = "SIP/2.0 200 OK\r\n"
			+ "Via: " + invite.getViaHeader().getValue() + "\r\n"
			+ "From: " + invite.getFromHeader().getValue() + "\r\n"
			+ "To: " + invite.getToHeader().getValue() + ";tag=callee\r\n"
			+ "Call-ID: " + invite.getCallIdHeader().getValue() + "\r\n"
			+ "CSeq: " + invite.getCSeqHeader().getValue() + "\r\n"
			+ "Contact: <sip:bob@127.0.0.1:" + socket.getLocalPort() + ">\r\n"
			+ "Content-Type: application/sdp\r\n"
			+ "Content-Length: " + OFFER.length() + "\r\n\r\n" + OFFER;
		byte[] data = response.getBytes();
		socket.send(new DatagramPacket(data, data.length, caller));
	}

	private static int freePort(InetAddress address) throws IOException {
		try (DatagramSocket socket = new DatagramSocket(0, address)) {
			return socket.getLocalPort();
		}
	}

	private static UserAgentListener ignore() {
		return (UserAgentListener) Proxy.newProxyInstance(TestCallWithoutOffer.class.getClassLoader(),
			new Class<?>[] { UserAgentListener.class }, (proxy, method, args) -> null);
	}

	private static final class NoStreamer implements MediaStreamer {
		@Override
		public boolean start() {
			return true;
		}

		@Override
		public boolean halt() {
			return true;
		}
	}

}
