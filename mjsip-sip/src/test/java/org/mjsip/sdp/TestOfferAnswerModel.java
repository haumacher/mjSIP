/*
 * Copyright (c) 2026 Bernhard Haumacher et al. All Rights Reserved.
 */
package org.mjsip.sdp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

/**
 * Test for {@link OfferAnswerModel}.
 */
class TestOfferAnswerModel {

	private static final String HEAD = "v=0\r\no=- 1 1 IN IP4 10.0.0.1\r\ns=-\r\n";

	private static final SdpMessage LOCAL = new SdpMessage(HEAD + "c=IN IP4 10.0.0.1\r\nt=0 0\r\n"
		+ "m=audio 4000 RTP/AVP 0 8\r\na=rtpmap:0 PCMU/8000\r\na=rtpmap:8 PCMA/8000\r\n");

	/** The answer must not contain the address of the remote party. */
	@Test
	void testAnswerToConnectionInMedia() {
		SdpMessage answer = OfferAnswerModel.matchSdp(LOCAL, new SdpMessage(HEAD + "t=0 0\r\n"
			+ "m=audio 5000 RTP/AVP 8\r\nc=IN IP4 10.0.0.2\r\n"));

		assertEquals("10.0.0.1", answer.getConnection().getAddress());
		MediaDescriptor audio = answer.getMediaDescriptor("audio");
		assertNull(audio.getConnection());
		assertEquals(4000, audio.getMediaField().getPort());
		assertEquals("8", audio.getMediaField().getFormats().trim());
	}

	/** A media without common format is rejected with port zero (RFC 3264, section 6). */
	@Test
	void testNoCommonFormat() {
		SdpMessage answer = OfferAnswerModel.matchSdp(LOCAL, new SdpMessage(HEAD + "t=0 0\r\n"
			+ "m=audio 5000 RTP/AVP 111 96\r\nc=IN IP4 10.0.0.2\r\na=rtpmap:111 opus/48000/2\r\n"));

		assertEquals(1, answer.getMediaDescriptors().size());
		MediaDescriptor audio = answer.getMediaDescriptor("audio");
		assertEquals(0, audio.getMediaField().getPort());
		assertEquals("111 96", audio.getMediaField().getFormats().trim());
	}

}
