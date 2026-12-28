/*
 * Copyright (c) 2026 Bernhard Haumacher et al. All Rights Reserved.
 */
package org.mjsip.sdp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;
import org.zoolu.net.AddressType;

/**
 * Test for parsing {@link SdpMessage}s.
 */
class TestSdpMessage {

	private static final String HEAD = "v=0\r\no=- 1 1 IN IP4 10.0.0.1\r\ns=-\r\n";

	private static final String TIME = "t=0 0\r\n";

	private static final String AUDIO = "m=audio 4000 RTP/AVP 0\r\n";

	private static final String PCMU = "a=rtpmap:0 PCMU/8000\r\n";

	/** The connection may be given for each media only (RFC 4566, section 5.7). */
	@Test
	void testConnectionInMediaOnly() {
		SdpMessage sdp = new SdpMessage(HEAD + TIME + AUDIO + "c=IN IP4 10.0.0.2\r\n" + PCMU);

		assertAudio(sdp);
		assertEquals("0 0", sdp.getTime().getValue().trim());
		assertEquals("10.0.0.2", sdp.getMediaDescriptors().get(0).getConnection().getAddress());
	}

	/** Bandwidth, title and key are allowed in both, the session and the media section. */
	@Test
	void testOptionalFieldsInMediaOnly() {
		String connection = "c=IN IP4 10.0.0.1\r\n";
		assertAudio(new SdpMessage(HEAD + connection + TIME + AUDIO + "b=AS:64\r\n" + PCMU));
		assertAudio(new SdpMessage(HEAD + connection + TIME + AUDIO + "i=Speech\r\n" + PCMU));
		assertAudio(new SdpMessage(HEAD + connection + TIME + AUDIO + "k=prompt\r\n" + PCMU));
	}

	@Test
	void testMultipleMedia() {
		SdpMessage sdp = new SdpMessage(HEAD + TIME + "a=group:BUNDLE 0 1\r\n" + AUDIO + "c=IN IP4 10.0.0.2\r\n" + PCMU
			+ "m=video 4002 RTP/AVP 96\r\n" + "c=IN IP4 10.0.0.3\r\n" + "a=rtpmap:96 VP8/90000\r\n");

		assertEquals(2, sdp.getMediaDescriptors().size());
		assertEquals("10.0.0.2", sdp.getMediaDescriptor("audio").getConnection().getAddress());
		assertEquals("10.0.0.3", sdp.getMediaDescriptor("video").getConnection().getAddress());
		assertEquals(1, sdp.getMediaDescriptor("audio").getAttributes().size());
		assertEquals(1, sdp.getMediaDescriptor("video").getAttributes().size());
		assertEquals(1, sdp.getAttributes().size());
	}

	/** A media description consisting of its <code>m=</code> line only must not hide the next one. */
	@Test
	void testMediaWithoutFields() {
		SdpMessage sdp = new SdpMessage(HEAD + "c=IN IP4 10.0.0.1\r\n" + TIME + AUDIO + "m=video 4002 RTP/AVP 96\r\n"
			+ "a=rtpmap:96 VP8/90000\r\n");

		assertEquals(2, sdp.getMediaDescriptors().size());
		assertEquals(0, sdp.getMediaDescriptor("audio").getAttributes().size());
		assertEquals(1, sdp.getMediaDescriptor("video").getAttributes().size());
	}

	/** Fields following the media section although they belong to the session (issue #30). */
	@Test
	void testMediaNotLast() {
		SdpMessage sdp = new SdpMessage("v=0\r\n" + AUDIO + PCMU + "o=- 1 1 IN IP4 10.0.0.1\r\ns=call\r\n"
			+ "c=IN IP4 10.0.0.2\r\n" + TIME);

		assertAudio(sdp);
		assertEquals("10.0.0.2", sdp.getConnection().getAddress());
		assertEquals("call", sdp.getSessionName().getValue().trim());
		assertEquals("0 0", sdp.getTime().getValue().trim());
	}

	@Test
	void testSessionFieldsInAnyOrder() {
		SdpMessage sdp = new SdpMessage("v=0\r\na=sendrecv\r\nt=0 0\r\nc=IN IP4 10.0.0.2\r\ns=call\r\n"
			+ "o=- 1 1 IN IP4 10.0.0.1\r\n" + AUDIO + PCMU);

		assertAudio(sdp);
		assertEquals("10.0.0.2", sdp.getConnection().getAddress());
		assertEquals("10.0.0.1", sdp.getOrigin().getAddress());
		assertEquals("call", sdp.getSessionName().getValue().trim());
		assertEquals(1, sdp.getAttributes().size());
	}

	/** An attribute preceding the connection of a media must not get lost. */
	@Test
	void testAttributeBeforeConnection() {
		SdpMessage sdp = new SdpMessage(HEAD + TIME + AUDIO + PCMU + "c=IN IP4 10.0.0.2\r\n");

		assertAudio(sdp);
		assertEquals("10.0.0.2", sdp.getMediaDescriptors().get(0).getConnection().getAddress());
	}

	@Test
	void testRegularMessage() {
		String source = HEAD + "c=IN IP4 10.0.0.1\r\n" + "b=AS:64\r\n" + TIME + "a=sendrecv\r\n" + AUDIO + PCMU
			+ "m=video 4002 RTP/AVP 96\r\n" + "a=rtpmap:96 VP8/90000\r\n";
		SdpMessage sdp = new SdpMessage(source);

		assertNull(sdp.getMediaDescriptors().get(0).getConnection());
		assertEquals(source, sdp.toString());
		assertEquals(source, new SdpMessage(source.replace("\r\n", "\n")).toString());
	}

	@Test
	void testNoMedia() {
		SdpMessage sdp = new SdpMessage(HEAD + TIME);
		assertEquals(0, sdp.getMediaDescriptors().size());
		assertEquals("0.0.0.0", sdp.getConnection().getAddress());
		assertEquals(0, new SdpMessage("").getMediaDescriptors().size());
	}

	/** The address type of an answer is chosen by the one of the offer. */
	@Test
	void testAddressTypeOfMediaConnection() {
		SdpMessage sdp = new SdpMessage(HEAD + TIME + AUDIO + "c=IN IP6 2001:db8::1\r\n" + PCMU);
		assertEquals(AddressType.IP6, sdp.getAddressType());
	}

	private static void assertAudio(SdpMessage sdp) {
		assertEquals(1, sdp.getMediaDescriptors().size());
		MediaDescriptor audio = sdp.getMediaDescriptors().get(0);
		assertEquals("audio", audio.getMediaField().getMediaType());
		assertEquals(4000, audio.getMediaField().getPort());
		assertEquals("0 PCMU/8000", audio.getAttribute("rtpmap").getAttributeValue().trim());
	}

}
