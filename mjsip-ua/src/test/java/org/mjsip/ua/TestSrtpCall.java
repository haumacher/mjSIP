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
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mjsip.media.FlowSpec;
import org.mjsip.media.MediaDesc;
import org.mjsip.media.MediaSpec;
import org.mjsip.media.MediaStreamer;
import org.mjsip.pool.PortConfig;
import org.mjsip.rtp.RtpPacket;
import org.mjsip.rtp.RtpSocket;
import org.mjsip.rtp.SrtpKey;
import org.mjsip.sdp.SdpMessage;
import org.mjsip.sip.address.NameAddress;
import org.mjsip.sip.call.Call;
import org.mjsip.sip.message.SipMessage;
import org.mjsip.sip.provider.SipConfig;
import org.mjsip.sip.provider.SipProvider;
import org.mjsip.time.ConfiguredScheduler;
import org.mjsip.time.SchedulerConfig;
import org.mjsip.ua.streamer.StreamerFactory;
import org.zoolu.net.IpAddress;
import org.zoolu.net.SocketAddress;
import org.zoolu.net.UdpSocket;

/**
 * Test for calls with media encrypted by SRTP.
 */
class TestSrtpCall {

	/** Maximum time to wait for an expected event. */
	private static final int TIMEOUT_MS = 5000;

	private Party _alice;

	private Party _bob;

	private Party _charlie;

	@AfterEach
	void tearDown() {
		if (_charlie != null) {
			_charlie.close();
		}
		_alice.close();
		_bob.close();
	}

	/** The callee encrypts the media without configuration, if the caller offers it. */
	@Test
	void testEncryptionOffered() throws Exception {
		call(config(true), true, config(false), true);

		_alice.awaitMedia();
		_bob.awaitMedia();
		assertNotNull(_alice._flow.getSrtp());
		assertNotNull(_bob._flow.getSrtp());
		assertAudio(_alice, _bob, 1);
		assertAudio(_bob, _alice, 1);
	}

	/** Without configuration, a call is not encrypted as before. */
	@Test
	void testNoEncryptionByDefault() throws Exception {
		call(config(false), true, config(false), true);

		_alice.awaitMedia();
		_bob.awaitMedia();
		assertNull(_alice._flow.getSrtp());
		assertNull(_bob._flow.getSrtp());
		assertAudio(_alice, _bob, 1);
		assertAudio(_bob, _alice, 1);
	}

	/** A callee insisting on encryption refuses a call without. */
	@Test
	void testUnencryptedCallRefused() throws Exception {
		call(config(false), true, config(true), true);

		assertEquals("failed: Not Acceptable Here", _alice.nextEvent());
		assertEquals("failed: No usable media offered", _bob.nextEvent());
		assertNull(_alice._flow);
		assertNull(_bob._flow);
	}

	/** A callee that cannot encrypt refuses the call, instead of accepting it without any media. */
	@Test
	void testEncryptionNotSupported() throws Exception {
		call(config(true), true, config(false), false);

		assertEquals("failed: Not Acceptable Here", _alice.nextEvent());
		assertEquals("failed: No usable media offered", _bob.nextEvent());
		assertNull(_alice._flow);
		assertNull(_bob._flow);
	}

	/** A caller insisting on encryption terminates the call, if the callee answers in clear text. */
	@Test
	void testEncryptionNotAccepted() throws Exception {
		_alice = new Party(config(true), true, 0);
		_bob = new Party(config(false), true, 1);
		_bob._answer = new SdpMessage("v=0\r\no=- 1 1 IN IP4 127.0.0.1\r\ns=-\r\nc=IN IP4 127.0.0.1\r\nt=0 0\r\nm=audio 4000 RTP/AVP 0\r\n");
		_alice._ua.call(NameAddress.parse("sip:bob@127.0.0.1:" + _bob._port), _alice._media);

		assertEquals("closed", _alice.nextEvent());
		assertEquals("closed", _bob.nextEvent());
		assertFalse(_alice._accepted);
		assertNull(_alice._flow);
		assertNull(_bob._flow);
	}

	/** Media that cannot be encrypted is not offered in clear text. */
	@Test
	void testCallerWithoutSupport() throws Exception {
		call(config(true), false, config(false), true);

		assertEquals("closed", _alice.nextEvent());
		assertNull(_alice._flow);
		assertNull(_bob._flow);
	}

	/** The caller leaves the offer to the callee. */
	@Test
	void testNoOffer() throws Exception {
		UAConfig alice = config(false);
		alice.setNoOffer(true);
		call(alice, true, config(true), true);

		_alice.awaitMedia();
		_bob.awaitMedia();
		assertNotNull(_alice._flow.getSrtp());
		assertAudio(_alice, _bob, 1);
		assertAudio(_bob, _alice, 1);
	}

	/** The answer of the caller is received after the call was accepted. */
	@Test
	void testNoOfferEncryptionNotAccepted() throws Exception {
		UAConfig alice = config(false);
		alice.setNoOffer(true);
		call(alice, false, config(true), true);

		assertEquals("closed", _bob.nextEvent());
		assertEquals("closed", _alice.nextEvent());
		assertNull(_alice._flow);
		assertNull(_bob._flow);
	}

	/** Without encryption, the callee may make the offer, too. */
	@Test
	void testNoOfferUnencrypted() throws Exception {
		UAConfig alice = config(false);
		alice.setNoOffer(true);
		call(alice, true, config(false), true);

		_alice.awaitMedia();
		_bob.awaitMedia();
		assertNull(_alice._flow.getSrtp());
		assertAudio(_alice, _bob, 1);
		assertAudio(_bob, _alice, 1);
	}

	/** The party that redirected the call must not know the keys of the redirected one. */
	@Test
	void testNewKeysAfterRedirect() throws Exception {
		_charlie = new Party(config(false), true, 2);
		_alice = new Party(config(true), true, 0);
		_bob = new Party(config(false), true, 1);
		_bob._redirect = "sip:charlie@127.0.0.1:" + _charlie._port;
		_alice._ua.call(NameAddress.parse("sip:bob@127.0.0.1:" + _bob._port), _alice._media);

		_alice.awaitMedia();
		_charlie.awaitMedia();
		assertAudio(_alice, _charlie, 1);
		assertAudio(_charlie, _alice, 1);

		String first = _bob._offer.getMediaDescriptor("audio").getAttribute("crypto").toString();
		String second = _charlie._offer.getMediaDescriptor("audio").getAttribute("crypto").toString();
		assertFalse(first.equals(second), "Key reused: " + second);
	}

	/** The remote party may change its key during the call. */
	@Test
	void testKeyChanged() throws Exception {
		call(config(true), true, config(false), true);
		_alice.awaitMedia();
		_bob.awaitMedia();
		assertAudio(_alice, _bob, 1);

		SrtpKey key = SrtpKey.generate(SrtpKey.Suite.AES_CM_128_HMAC_SHA1_80);
		_alice._ua.modify(modification("RTP/SAVP", "a=crypto:1 " + key.toAttribute(1).getAttributeValue().trim().substring(2) + "\r\n"));

		// The new key is in use, as soon as the answer has been received.
		assertEquals("modified", _alice.nextEvent());
		assertAudio(_alice, _bob, 2);
		assertAudio(_bob, _alice, 2);
	}

	/** An encrypted call must not be continued without encryption. */
	@Test
	void testDowngradeRefused() throws Exception {
		call(config(true), true, config(false), true);
		_alice.awaitMedia();
		_bob.awaitMedia();

		_alice._ua.modify(modification("RTP/AVP", ""));

		assertEquals("failed: Not Acceptable Here", _alice.nextEvent());
		assertAudio(_alice, _bob, 1);
		assertAudio(_bob, _alice, 1);
	}

	private SdpMessage modification(String transport, String attributes) {
		return new SdpMessage("v=0\r\no=- 1 2 IN IP4 127.0.0.1\r\ns=-\r\nc=IN IP4 127.0.0.1\r\nt=0 0\r\n"
			+ "m=audio " + _alice._flow.getLocalPort() + " " + transport + " 0\r\n" + attributes);
	}

	private void call(UAConfig alice, boolean aliceSupport, UAConfig bob, boolean bobSupport) throws IOException {
		_alice = new Party(alice, aliceSupport, 0);
		_bob = new Party(bob, bobSupport, 1);
		_alice._ua.call(NameAddress.parse("sip:bob@127.0.0.1:" + _bob._port), _alice._media);
	}

	private static UAConfig config(boolean srtp) {
		UAConfig config = new UAConfig();
		config.setSipUser("user");
		config.setRegister(false);
		config.setSrtp(srtp);
		return config;
	}

	/** Checks that a packet is received unmodified. */
	private static void assertAudio(Party from, Party to, int number) throws IOException {
		byte[] payload = new byte[160];
		payload[7] = (byte) number;
		from._socket.send(new RtpPacket(0, 17, number, 160L * number, payload, 0, payload.length));

		RtpPacket received = new RtpPacket(new byte[2000], 0);
		to._socket.receive(received);
		assertEquals(172, received.getPacketLength());
		assertEquals(number, received.getSequenceNumber());
		assertEquals(number, received.getPacketBuffer()[received.getHeaderLength() + 7]);
	}

	/**
	 * A user agent accepting all incoming calls.
	 */
	private static class Party implements UserAgentListenerAdapter, StreamerFactory, MediaStreamer {

		final int _port;

		final RegisteringUserAgent _ua;

		final MediaAgent _media;

		volatile FlowSpec _flow;

		volatile SdpMessage _offer;

		/** Whether an outgoing call was reported as accepted. */
		volatile boolean _accepted;

		/** The fixed answer to calls, <code>null</code> to negotiate it. */
		volatile SdpMessage _answer;

		private Call _incoming;

		/** The address to redirect calls to, <code>null</code> to accept them. */
		volatile String _redirect;

		RtpSocket _socket;

		private final SipProvider _provider;

		private final boolean _supportsSrtp;

		private UdpSocket _udp;

		private final BlockingQueue<String> _events = new LinkedBlockingQueue<>();

		private final BlockingQueue<FlowSpec> _started = new LinkedBlockingQueue<>();

		Party(UAConfig config, boolean supportsSrtp, int index) throws IOException {
			_supportsSrtp = supportsSrtp;
			try (DatagramSocket socket = new DatagramSocket(0, InetAddress.getByName("127.0.0.1"))) {
				_port = socket.getLocalPort();
			}

			SipConfig sipConfig = new SipConfig();
			sipConfig.setViaAddrIPv4("127.0.0.1");
			sipConfig.setHostPort(_port);
			sipConfig.setTransportProtocols(new String[] { "udp" });
			sipConfig.normalize();
			config.normalize(sipConfig);

			PortConfig ports = new PortConfig();
			ports.setMediaPort(52000 + 100 * index);

			_provider = new SipProvider(sipConfig, new ConfiguredScheduler(new SchedulerConfig()));
			_media = new MediaAgent(new MediaDesc[] {
				new MediaDesc("audio", 0, "RTP/AVP", new MediaSpec[] { MediaSpec.getWellKnown(0) }) }, this);
			_ua = new RegisteringUserAgent(_provider, ports.createPool(), config, this) {
				@Override
				public void onCallInvite(Call call, NameAddress callee, NameAddress caller, SdpMessage sdp, SipMessage invite) {
					_offer = sdp;
					_incoming = call;
					super.onCallInvite(call, callee, caller, sdp, invite);
				}

				@Override
				public void onCallModifyAccepted(Call call, SdpMessage sdp, SipMessage resp) {
					super.onCallModifyAccepted(call, sdp, resp);
					_events.add("modified");
				}
			};
		}

		void awaitMedia() throws InterruptedException {
			assertNotNull(_started.poll(TIMEOUT_MS, TimeUnit.MILLISECONDS));
		}

		String nextEvent() throws InterruptedException {
			return _events.poll(TIMEOUT_MS, TimeUnit.MILLISECONDS);
		}

		void close() {
			_provider.halt();
			if (_udp != null) {
				_udp.close();
			}
		}

		@Override
		public void onUaIncomingCall(UserAgent ua, NameAddress callee, NameAddress caller, MediaDesc[] media) {
			if (_redirect != null) {
				ua.redirect(NameAddress.parse(_redirect));
			} else if (_answer != null) {
				_incoming.accept(_answer);
			} else {
				ua.accept(_media);
			}
		}

		@Override
		public void onUaCallAccepted(UserAgent ua) {
			_accepted = true;
		}

		@Override
		public void onUaCallFailed(UserAgent ua, String reason) {
			_events.add("failed: " + reason);
		}

		@Override
		public void onUaCallClosed(UserAgent ua) {
			_events.add("closed");
		}

		@Override
		public boolean supportsSrtp(String mediaType) {
			return _supportsSrtp;
		}

		@Override
		public MediaStreamer createMediaStreamer(Executor executor, FlowSpec flow) {
			assertTrue(_supportsSrtp || flow.getSrtp() == null);
			assertFalse(flow.getRemotePort() == 0);
			try {
				_udp = flow.getSrtp() == null ? new UdpSocket(flow.getLocalPort()) : flow.getSrtp().createRtpSocket(flow.getLocalPort());
				_udp.setSoTimeout(TIMEOUT_MS);
				_socket = new RtpSocket(_udp, new SocketAddress(IpAddress.getByName(flow.getRemoteAddress()), flow.getRemotePort()));
			} catch (IOException ex) {
				throw new IllegalStateException(ex);
			}
			_flow = flow;
			_started.add(flow);
			return this;
		}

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
