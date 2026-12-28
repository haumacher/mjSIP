/*
 * Copyright (c) 2026 Bernhard Haumacher et al. All Rights Reserved.
 */
package org.mjsip.sip.call;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mjsip.sip.message.SipMessage;

/**
 * Test for receiving DTMF signals in SIP INFO messages.
 */
class TestDtmfInfo {

	@ParameterizedTest
	@ValueSource(strings = {
		"Signal=5\r\nDuration=160\r\n",
		"Signal=5\r\nDuration=160",
		"Signal= 5\r\nDuration= 160\r\n",
		"Duration=160\r\nSignal=5",
		"Signal=5\nDuration=160",
		"signal=5\r\nduration=160\r\n",
		"\r\nSignal=5\r\n\r\nDuration=160\r\n\r\n",
	})
	void testParseRelay(String body) {
		DTMFInfo dtmf = DTMFInfo.parse(body);
		assertEquals("5", dtmf.getSignal());
		assertEquals(160, dtmf.getDuration());
	}

	/** The last line of the body must be evaluated, even if it is not terminated. */
	@Test
	void testParseUnterminatedSignal() {
		assertEquals("#", DTMFInfo.parse("Signal=#").getSignal());
	}

	/** A line without separator must not take its value from the next line. */
	@Test
	void testParseLineWithoutSeparator() {
		assertEquals("5", DTMFInfo.parse("garbage\r\nSignal=5\r\n").getSignal());
	}

	/** The key pressed is known, even if the duration is not understood. */
	@Test
	void testParseInvalidDuration() {
		DTMFInfo dtmf = DTMFInfo.parse("Signal=5\r\nDuration=long\r\n");
		assertEquals("5", dtmf.getSignal());
		assertEquals(new DTMFInfo("5").getDuration(), dtmf.getDuration());
	}

	@ParameterizedTest
	@ValueSource(strings = {
		"application/dtmf-relay",
		"Application/DTMF-Relay",
		"application/dtmf-relay;charset=utf-8",
	})
	void testRelayDispatch(String contentType) {
		assertEquals(List.of("5"), signals(contentType, "Signal=5\r\nDuration=160\r\n"));
	}

	@ParameterizedTest
	@ValueSource(strings = { "application/dtmf", "APPLICATION/DTMF" })
	void testPlainDispatch(String contentType) {
		assertEquals(List.of("5"), signals(contentType, "5\r\n"));
	}

	/** An event without signal must not be reported as key press. */
	@Test
	void testNoSignal() {
		assertTrue(signals("application/dtmf-relay", "Duration=160\r\n").isEmpty());
		assertTrue(signals("application/dtmf-relay", null).isEmpty());
		assertTrue(signals("application/dtmf", null).isEmpty());
		assertTrue(signals("text/plain", "Signal=5\r\n").isEmpty());
	}

	/** Delivers an INFO message with the given contents and returns the reported signals. */
	private static List<String> signals(String contentType, String body) {
		SipMessage msg = new SipMessage();
		if (body != null) {
			msg.setBody(contentType, body.getBytes());
		}
		List<String> signals = new ArrayList<>();
		new CallListenerAdapter() {
			@Override
			protected void onDtmfInfo(Call call, SipMessage info, DTMFInfo dtmf) {
				signals.add(dtmf.getSignal());
			}
		}.onCallInfo(null, null, body == null ? contentType : msg.getContentTypeHeader().getContentType(), msg.getBody(), msg);
		return signals;
	}

}
