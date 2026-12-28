/*
 * Copyright (c) 2026 Bernhard Haumacher et al. All Rights Reserved.
 */
package org.mjsip.rtp;

import java.io.IOException;
import java.net.SocketException;
import java.net.SocketTimeoutException;

import org.slf4j.LoggerFactory;
import org.zoolu.net.UdpPacket;
import org.zoolu.net.UdpSocket;

/**
 * Encryption of a single media stream with SRTP (RFC 3711).
 * 
 * <p>
 * All packets sent and received with the sockets of this session are protected. Therefore, senders
 * and receivers do not have to know about the encryption.
 * </p>
 */
public class SrtpSession {

	private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(SrtpSession.class);

	private SrtpKey _localKey;

	private SrtpKey _remoteKey;

	private volatile SrtpTransform _sender;

	private volatile SrtpTransform _receiver;

	/**
	 * Creates a {@link SrtpSession}.
	 *
	 * @param localKey
	 *        The key for sending packets.
	 * @param remoteKey
	 *        The key of the remote party for receiving packets.
	 */
	public SrtpSession(SrtpKey localKey, SrtpKey remoteKey) {
		setKeys(localKey, remoteKey);
	}

	/**
	 * Continues with the given keys, e.g. after the remote party has modified the session.
	 * 
	 * <p>
	 * A key that has not changed must not start from the beginning, since it would be used twice for
	 * the same packet number.
	 * </p>
	 */
	public final synchronized void setKeys(SrtpKey localKey, SrtpKey remoteKey) {
		if (!localKey.equals(_localKey)) {
			_localKey = localKey;
			_sender = new SrtpTransform(localKey);
		}
		if (!remoteKey.equals(_remoteKey)) {
			_remoteKey = remoteKey;
			_receiver = new SrtpTransform(remoteKey);
		}
	}

	/**
	 * Creates a socket for exchanging RTP packets.
	 * 
	 * @param port
	 *        The local port.
	 */
	public UdpSocket createRtpSocket(int port) throws SocketException {
		return new SecureSocket(port) {
			@Override
			protected byte[] protect(byte[] data, int offset, int length) {
				return _sender.protectRtp(data, offset, length);
			}

			@Override
			protected int unprotect(byte[] data, int offset, int length) {
				return _receiver.unprotectRtp(data, offset, length);
			}
		};
	}

	/**
	 * Creates a socket for exchanging RTCP packets.
	 * 
	 * @param port
	 *        The local port.
	 */
	public UdpSocket createRtcpSocket(int port) throws SocketException {
		return new SecureSocket(port) {
			@Override
			protected byte[] protect(byte[] data, int offset, int length) {
				return _sender.protectRtcp(data, offset, length);
			}

			@Override
			protected int unprotect(byte[] data, int offset, int length) {
				return _receiver.unprotectRtcp(data, offset, length);
			}
		};
	}

	@Override
	public synchronized String toString() {
		return "SRTP(" + _localKey + ")";
	}

	/**
	 * {@link UdpSocket} that never sends unprotected packets, and ignores received ones that are not
	 * authentic.
	 */
	private abstract static class SecureSocket extends UdpSocket {

		private boolean _reported;

		SecureSocket(int port) throws SocketException {
			super(port);
		}

		protected abstract byte[] protect(byte[] data, int offset, int length);

		protected abstract int unprotect(byte[] data, int offset, int length);

		@Override
		public void send(UdpPacket packet) throws IOException {
			byte[] data = protect(packet.getData(), packet.getOffset(), packet.getLength());
			if (data == null) {
				throw new IOException("Packet cannot be sent encrypted (length=" + packet.getLength() + ").");
			}
			super.send(new UdpPacket(data, data.length, packet.getIpAddress(), packet.getPort()));
		}

		@Override
		public void receive(UdpPacket packet) throws IOException {
			byte[] buffer = packet.getData();
			int offset = packet.getOffset();
			int capacity = packet.getLength();

			// Note: Ignored packets must not extend the time the caller is willing to wait.
			int timeout = getSoTimeout();
			long start = System.nanoTime();
			while (true) {
				packet.setData(buffer, offset, capacity);
				super.receive(packet);

				int length = unprotect(buffer, offset, packet.getLength());
				if (length >= 0) {
					packet.setData(buffer, offset, length);
					return;
				}

				if (!_reported) {
					_reported = true;
					LOG.warn("Ignoring packets from {}:{} that are not encrypted as negotiated.", packet.getIpAddress(),
						Integer.valueOf(packet.getPort()));
				}
				if (timeout > 0 && System.nanoTime() - start >= timeout * 1000000L) {
					throw new SocketTimeoutException("No authentic packet received.");
				}
			}
		}
	}

}
