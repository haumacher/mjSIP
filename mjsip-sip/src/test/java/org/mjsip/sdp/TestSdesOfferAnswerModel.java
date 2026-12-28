/*
 * Copyright (c) 2026 Bernhard Haumacher et al. All Rights Reserved.
 */
package org.mjsip.sdp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mjsip.rtp.SrtpKey;
import org.mjsip.sdp.field.CryptoAttributeField;

/**
 * Test for negotiating encrypted media with {@link OfferAnswerModel} and {@link SdesOfferAnswerModel}.
 */
class TestSdesOfferAnswerModel {

	private static final String LOCAL_80 = "AES_CM_128_HMAC_SHA1_80 inline:bG9jYWxsb2NhbGxvY2FsbG9jYWxsb2NhbGxvY2Fs";

	private static final String LOCAL_32 = "AES_CM_128_HMAC_SHA1_32 inline:TE9DQUxMT0NBTExPQ0FMTE9DQUxMT0NBTExPQ0FM";

	private static final String REMOTE_KEY = "inline:cmVtb3RlcmVtb3RlcmVtb3RlcmVtb3RlcmVtb3Rl";

	private static final SdpMessage OPTIONAL = sdp("RTP/AVP", "1 " + LOCAL_80, "2 " + LOCAL_32);

	private static final SdpMessage REQUIRED = sdp("RTP/SAVP", "1 " + LOCAL_80, "2 " + LOCAL_32);

	/** The order of the offer decides, the answer has the tag of the offer and the local key. */
	@Test
	void testFirstSupportedOfferSelected() {
		SdpMessage offer = sdp("RTP/SAVP", "3 AES_256_CM_HMAC_SHA1_80 " + REMOTE_KEY,
			"7 AES_CM_128_HMAC_SHA1_32 " + REMOTE_KEY, "9 AES_CM_128_HMAC_SHA1_80 " + REMOTE_KEY);

		for (SdpMessage local : new SdpMessage[] { OPTIONAL, REQUIRED }) {
			assertEncrypted("7 " + LOCAL_32, local, offer);
		}
	}

	/** The local offer and the answer of the remote party lead to the key belonging to the answer. */
	@Test
	void testAnswerToLocalOffer() {
		assertEncrypted("2 " + LOCAL_32, REQUIRED, sdp("RTP/SAVP", "2 AES_CM_128_HMAC_SHA1_32 " + REMOTE_KEY));
	}

	/** Matching the answer with the offer again must not change it. */
	@Test
	void testMatchingAnswerAgain() {
		SdpMessage offer = sdp("RTP/SAVP", "7 AES_CM_128_HMAC_SHA1_32 " + REMOTE_KEY, "9 AES_CM_128_HMAC_SHA1_80 " + REMOTE_KEY);
		assertEncrypted("7 " + LOCAL_32, OfferAnswerModel.matchSdp(OPTIONAL, offer), offer);
	}

	@Test
	void testEncryptionNotForced() {
		MediaDescriptor audio = match(OPTIONAL, sdp("RTP/AVP"));
		assertEquals(4000, audio.getMediaField().getPort());
		assertEquals("RTP/AVP", audio.getMediaField().getTransport());
		assertNull(audio.getAttribute("crypto"));
	}

	/** Encrypted media must not be downgraded, neither initially nor when modifying the call. */
	@Test
	void testUnencryptedRejected() {
		assertRejected(REQUIRED, sdp("RTP/AVP"));
		assertRejected(REQUIRED, sdp("RTP/AVP", "1 AES_CM_128_HMAC_SHA1_80 " + REMOTE_KEY));

		SdpMessage active = OfferAnswerModel.matchSdp(OPTIONAL, sdp("RTP/SAVP", "1 AES_CM_128_HMAC_SHA1_80 " + REMOTE_KEY));
		assertRejected(active, sdp("RTP/AVP"));
	}

	/** Media must not be answered as encrypted, if the packets could not be understood. */
	@ParameterizedTest
	@ValueSource(strings = {
		"1 AES_256_CM_HMAC_SHA1_80 inline:cmVtb3RlcmVtb3RlcmVtb3RlcmVtb3RlcmVtb3Rl",
		"1 AES_CM_128_HMAC_SHA1_80 inline:cmVtb3RlcmVtb3RlcmVtb3RlcmVtb3RlcmVtb3Rl|2^20|1:4",
		"1 AES_CM_128_HMAC_SHA1_80 inline:cmVtb3RlcmVtb3RlcmVtb3RlcmVtb3RlcmVtb3Rl|1:4",
		"1 AES_CM_128_HMAC_SHA1_80 inline:cmVtb3RlcmVtb3RlcmVtb3RlcmVtb3RlcmVtb3Rl UNENCRYPTED_SRTP",
		"1 AES_CM_128_HMAC_SHA1_80 inline:cmVtb3RlcmVtb3RlcmVtb3RlcmVtb3RlcmVtb3Rl KDR=1",
		"1 AES_CM_128_HMAC_SHA1_80 inline:c2hvcnQ=",
		"1 AES_CM_128_HMAC_SHA1_80 inline:%%%",
		"1 AES_CM_128_HMAC_SHA1_80 other:cmVtb3RlcmVtb3RlcmVtb3RlcmVtb3RlcmVtb3Rl",
		"1 AES_CM_128_HMAC_SHA1_80",
		"1",
	})
	void testUnsupportedParameters(String crypto) {
		assertRejected(OPTIONAL, sdp("RTP/SAVP", crypto));
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"1 AES_CM_128_HMAC_SHA1_80 inline:cmVtb3RlcmVtb3RlcmVtb3RlcmVtb3RlcmVtb3Rl|2^48",
		"1 AES_CM_128_HMAC_SHA1_80 inline:cmVtb3RlcmVtb3RlcmVtb3RlcmVtb3RlcmVtb3Rl WSH=128",
		"1 AES_CM_128_HMAC_SHA1_80 inline:cmVtb3RlcmVtb3RlcmVtb3RlcmVtb3RlcmVtb3Rl -OTHER=1",
	})
	void testIgnoredParameters(String crypto) {
		assertEncrypted("1 " + LOCAL_80, OPTIONAL, sdp("RTP/SAVP", crypto));
	}

	/** Other secure transports need a key exchange or feedback that is not supported. */
	@ParameterizedTest
	@ValueSource(strings = { "UDP/TLS/RTP/SAVPF", "UDP/TLS/RTP/SAVP", "RTP/SAVPF" })
	void testUnsupportedTransport(String transport) {
		assertRejected(OPTIONAL, sdp(transport, "1 AES_CM_128_HMAC_SHA1_80 " + REMOTE_KEY));
	}

	@Test
	void testNoLocalSupport() {
		assertRejected(sdp("RTP/AVP"), sdp("RTP/SAVP", "1 AES_CM_128_HMAC_SHA1_80 " + REMOTE_KEY));
	}

	/** The log must not allow to decrypt a recorded call. */
	@Test
	void testKeysNotLogged() {
		String log = SdesOfferAnswerModel.withoutKeys(sdp("RTP/SAVP", "1 " + LOCAL_80 + "|2^20", "2 " + LOCAL_32)).toString();
		assertEquals(sdp("RTP/SAVP", "1 AES_CM_128_HMAC_SHA1_80 inline:***|2^20", "2 AES_CM_128_HMAC_SHA1_32 inline:***").toString(), log);
	}

	@Test
	void testKeyRoundTrip() {
		for (SrtpKey.Suite suite : SrtpKey.Suite.values()) {
			SrtpKey key = SrtpKey.generate(suite);
			assertEquals(key, SrtpKey.parse(new CryptoAttributeField(key.toAttribute(3))));
			assertEquals(suite.getName(), key.toString());
		}
	}

	private static void assertEncrypted(String expectedCrypto, SdpMessage local, SdpMessage remote) {
		MediaDescriptor audio = match(local, remote);
		assertEquals(4000, audio.getMediaField().getPort());
		assertEquals("RTP/SAVP", audio.getMediaField().getTransport());
		assertEquals(1, audio.getAttributes("crypto").length);
		CryptoAttributeField crypto = new CryptoAttributeField(audio.getAttribute("crypto"));
		assertEquals(expectedCrypto, crypto.getAttributeValue().trim());
		assertNotNull(SdesOfferAnswerModel.getKey(remote.getMediaDescriptor("audio"), crypto.getTag()));
	}

	private static void assertRejected(SdpMessage local, SdpMessage remote) {
		MediaDescriptor audio = match(local, remote);
		assertEquals(0, audio.getMediaField().getPort());
		assertNull(audio.getAttribute("crypto"));
	}

	private static MediaDescriptor match(SdpMessage local, SdpMessage remote) {
		return new SdpMessage(OfferAnswerModel.matchSdp(local, remote).toString()).getMediaDescriptor("audio");
	}

	private static SdpMessage sdp(String transport, String... cryptos) {
		StringBuilder sdp = new StringBuilder("v=0\r\no=- 1 1 IN IP4 10.0.0.1\r\ns=-\r\nc=IN IP4 10.0.0.1\r\nt=0 0\r\n");
		sdp.append("m=audio 4000 ").append(transport).append(" 0\r\na=rtpmap:0 PCMU/8000\r\n");
		for (String crypto : cryptos) {
			sdp.append("a=crypto:").append(crypto).append("\r\n");
		}
		return new SdpMessage(sdp.toString());
	}

}
