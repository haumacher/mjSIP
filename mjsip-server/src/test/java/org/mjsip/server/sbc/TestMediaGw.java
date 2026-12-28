/*
 * Copyright (c) 2026 Bernhard Haumacher et al. All Rights Reserved.
 */
package org.mjsip.server.sbc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.mjsip.pool.PortConfig;
import org.mjsip.sdp.MediaDescriptor;
import org.mjsip.sdp.SdpMessage;
import org.mjsip.sip.message.SipMessage;
import org.zoolu.net.SocketAddress;

/**
 * Test for {@link MediaGw}.
 */
class TestMediaGw {

	private static final String HEAD = "v=0\r\no=- 1 1 IN IP4 10.0.0.1\r\ns=-\r\n";

	/** Media must not bypass the gateway, if the address is given for the media only. */
	@Test
	void testConnectionInMedia() {
		List<SocketAddress> peers = new ArrayList<>();
		MediaGw gateway = gateway(peers);

		SdpMessage offer = gateway.processSessionDescriptor(message("INVITE sip:bob@example.com SIP/2.0",
			HEAD + "t=0 0\r\nm=audio 4000 RTP/AVP 0\r\nc=IN IP4 10.0.0.2\r\n"
				+ "m=video 4002 RTP/AVP 96\r\nc=IN IP4 10.0.0.3\r\n")).getSdpBody();

		assertEquals("192.0.2.1", offer.getConnection().getAddress());
		assertEquals(2, offer.getMediaDescriptors().size());
		for (MediaDescriptor media : offer.getMediaDescriptors()) {
			assertEquals("192.0.2.1", media.getConnection().getAddress());
		}

		SdpMessage answer = gateway.processSessionDescriptor(message("SIP/2.0 200 OK",
			HEAD + "c=IN IP4 10.0.0.4\r\nt=0 0\r\nm=audio 5000 RTP/AVP 0\r\nm=video 5002 RTP/AVP 96\r\n")).getSdpBody();

		assertEquals("192.0.2.1", answer.getConnection().getAddress());
		assertNull(answer.getMediaDescriptor("audio").getConnection());
		assertEquals("[10.0.0.2:4000, 10.0.0.4:5000, 10.0.0.3:4002, 10.0.0.4:5002]", peers.toString());
	}

	/** A gateway recording the addresses to relay between. */
	private static MediaGw gateway(List<SocketAddress> peers) {
		SessionBorderControllerProfile profile = new SessionBorderControllerProfile();
		profile.mediaAddr = "192.0.2.1";
		return new MediaGw(null, new PortConfig().createPool(), profile) {
			@Override
			protected SymmetricUdpRelay createSymmetricUdpRelay(Masquerade left, Masquerade right) {
				peers.add(left.getPeerSoaddr());
				peers.add(right.getPeerSoaddr());
				return null;
			}
		};
	}

	private static SipMessage message(String firstLine, String sdp) {
		return new SipMessage(firstLine + "\r\n"
			+ "Via: SIP/2.0/UDP client.example.com:5060;branch=z9hG4bK74bf9\r\n"
			+ "From: <sip:alice@example.com>;tag=1\r\n"
			+ "To: <sip:bob@example.com>\r\n"
			+ "Call-ID: call@client.example.com\r\n"
			+ "CSeq: 1 INVITE\r\n"
			+ "Content-Type: application/sdp\r\n"
			+ "Content-Length: " + sdp.length() + "\r\n\r\n" + sdp);
	}

}
