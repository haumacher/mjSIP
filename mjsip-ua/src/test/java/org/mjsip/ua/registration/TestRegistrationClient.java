/*
 * Copyright (c) 2026 Bernhard Haumacher et al. All Rights Reserved.
 */
package org.mjsip.ua.registration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;
import org.mjsip.sip.address.SipURI;
import org.mjsip.sip.message.SipMessage;
import org.mjsip.sip.provider.SipConfig;
import org.mjsip.sip.provider.SipProvider;
import org.mjsip.time.ConfiguredScheduler;
import org.mjsip.time.SchedulerConfig;
import org.mjsip.ua.UAConfig;

/**
 * Test for the requests sent by a {@link RegistrationClient}.
 */
class TestRegistrationClient {

	/** Maximum time to wait for a request. */
	private static final int TIMEOUT_MS = 5000;

	/** The registrar must be told about the methods configured for the {@link SipProvider}. */
	@Test
	void testRegisterAnnouncesAllowedMethods() throws IOException {
		SipMessage request = request(new String[] { "INVITE", "ACK", "BYE" }, RegistrationClient::register);
		assertTrue(request.isRegister());
		assertTrue(request.hasAllowHeader());
		assertEquals("INVITE,ACK,BYE", request.getAllowHeader().getValue());
	}

	@Test
	void testUnregisterAllAnnouncesAllowedMethods() throws IOException {
		SipMessage request = request(new String[] { "INVITE", "ACK", "BYE" }, RegistrationClient::unregisterall);
		assertEquals("INVITE,ACK,BYE", request.getAllowHeader().getValue());
	}

	/** An empty header would announce that no method at all is supported. */
	@Test
	void testNoAllowHeaderWithoutMethods() throws IOException {
		assertFalse(request(null, RegistrationClient::register).hasAllowHeader());
		assertFalse(request(new String[0], RegistrationClient::register).hasAllowHeader());
	}

	/** Performs the given operation and returns the request the registrar receives. */
	private static SipMessage request(String[] allowedMethods, Consumer<RegistrationClient> operation) throws IOException {
		InetAddress localhost = InetAddress.getByName("127.0.0.1");
		try (DatagramSocket registrar = new DatagramSocket(0, localhost)) {
			registrar.setSoTimeout(TIMEOUT_MS);

			SipConfig sipConfig = new SipConfig();
			sipConfig.setViaAddrIPv4("127.0.0.1");
			sipConfig.setHostPort(freePort(localhost));
			sipConfig.setTransportProtocols(new String[] { "udp" });
			sipConfig.setAllowedMethods(allowedMethods);
			sipConfig.normalize();

			SipProvider provider = new SipProvider(sipConfig, new ConfiguredScheduler(new SchedulerConfig()));
			try {
				UAConfig config = new UAConfig();
				config.setSipUser("alice");
				config.setRegistrar(new SipURI("127.0.0.1", registrar.getLocalPort()));
				config.normalize(sipConfig);

				operation.accept(new RegistrationClient(provider, config, null));

				DatagramPacket packet = new DatagramPacket(new byte[8192], 8192);
				registrar.receive(packet);
				return new SipMessage(packet.getData(), 0, packet.getLength());
			} finally {
				provider.halt();
			}
		}
	}

	private static int freePort(InetAddress address) throws IOException {
		try (DatagramSocket socket = new DatagramSocket(0, address)) {
			return socket.getLocalPort();
		}
	}

}
