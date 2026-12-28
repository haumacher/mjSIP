/*
 * Copyright (c) 2026 Bernhard Haumacher et al. All Rights Reserved.
 */
package org.mjsip.rtp;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Protects or restores the RTP and RTCP packets sent by one party of a session (RFC 3711).
 * 
 * <p>
 * An instance must be used for one direction only, since it keeps track of the packets processed.
 * </p>
 */
class SrtpTransform {

	/** Length of the fixed part of a RTP header. */
	private static final int RTP_HEADER = 12;

	/** Length of the RTCP header that is not encrypted. */
	private static final int RTCP_HEADER = 8;

	/** Length of the index following a RTCP packet. */
	private static final int RTCP_INDEX = 4;

	/** Length of the authentication tag of a RTCP packet, the same for all supported suites. */
	private static final int RTCP_TAG = 10;

	/** Bit set in the RTCP index, if the packet is encrypted. */
	private static final int RTCP_ENCRYPTED = 0x80000000;

	/** Number of packets for which repeated ones are detected. */
	private static final int REPLAY_WINDOW = 64;

	/** Length of the key authenticating packets. */
	private static final int AUTH_KEY = 20;

	private final Keys _rtpKeys;

	private final Keys _rtcpKeys;

	private final int _rtpTag;

	/** The packets processed by SSRC. */
	private final Map<Integer, Progress> _rtp = new HashMap<>();

	private final Map<Integer, Progress> _rtcp = new HashMap<>();

	/**
	 * Creates a {@link SrtpTransform}.
	 */
	SrtpTransform(SrtpKey masterKey) {
		_rtpTag = masterKey.getSuite().getRtpTagLength();
		_rtpKeys = new Keys(masterKey, 0);
		_rtcpKeys = new Keys(masterKey, 3);
	}

	/**
	 * Encrypts and authenticates a RTP packet.
	 * 
	 * @return The packet to send, or <code>null</code>, if the given data is not a valid RTP packet or
	 *         was sent before. Encrypting other data with the same sequence number would reveal both.
	 */
	synchronized byte[] protectRtp(byte[] data, int offset, int length) {
		int header = rtpHeaderLength(data, offset, length);
		if (header < 0) {
			return null;
		}

		int ssrc = readInt(data, offset + 8);
		Progress progress = _rtp.computeIfAbsent(ssrc, key -> new Progress());
		long index = progress.estimate(readShort(data, offset + 2));
		if (index <= progress._highest) {
			return null;
		}
		progress.add(index);

		byte[] result = Arrays.copyOf(Arrays.copyOfRange(data, offset, offset + length), length + _rtpTag);
		_rtpKeys.crypt(result, header, length - header, ssrc, index);
		byte[] tag = _rtpKeys.authenticate(result, 0, length, (int) (index >>> 16));
		System.arraycopy(tag, 0, result, length, _rtpTag);
		return result;
	}

	/**
	 * Checks and decrypts a RTP packet in place.
	 * 
	 * @return The length of the decrypted packet, or <code>-1</code>, if the packet must be ignored.
	 */
	synchronized int unprotectRtp(byte[] data, int offset, int length) {
		int packetLength = length - _rtpTag;
		int header = rtpHeaderLength(data, offset, packetLength);
		if (header < 0) {
			return -1;
		}

		int ssrc = readInt(data, offset + 8);
		Progress known = _rtp.get(ssrc);
		Progress progress = known == null ? new Progress() : known;
		long index = progress.estimate(readShort(data, offset + 2));
		if (index < 0 || progress.isRepeated(index)) {
			return -1;
		}

		byte[] tag = _rtpKeys.authenticate(data, offset, packetLength, (int) (index >>> 16));
		if (!isEqual(tag, _rtpTag, data, offset + packetLength)) {
			return -1;
		}

		// Note: State is only changed for authentic packets.
		if (known == null) {
			_rtp.put(ssrc, progress);
		}
		progress.add(index);

		_rtpKeys.crypt(data, offset + header, packetLength - header, ssrc, index);
		return packetLength;
	}

	/**
	 * Encrypts and authenticates a RTCP packet.
	 * 
	 * @return The packet to send, or <code>null</code>, if the given data is not a valid RTCP packet.
	 */
	synchronized byte[] protectRtcp(byte[] data, int offset, int length) {
		if (length < RTCP_HEADER) {
			return null;
		}

		int ssrc = readInt(data, offset + 4);
		Progress progress = _rtcp.computeIfAbsent(ssrc, key -> new Progress());
		long index = progress._highest + 1;
		if (index > Integer.MAX_VALUE) {
			return null;
		}
		progress.add(index);

		int authenticated = length + RTCP_INDEX;
		byte[] result = Arrays.copyOf(Arrays.copyOfRange(data, offset, offset + length), authenticated + RTCP_TAG);
		_rtcpKeys.crypt(result, RTCP_HEADER, length - RTCP_HEADER, ssrc, index);
		writeInt(result, length, (int) index | RTCP_ENCRYPTED);
		byte[] tag = _rtcpKeys.authenticate(result, 0, authenticated, null);
		System.arraycopy(tag, 0, result, authenticated, RTCP_TAG);
		return result;
	}

	/**
	 * Checks and decrypts a RTCP packet in place.
	 * 
	 * @return The length of the decrypted packet, or <code>-1</code>, if the packet must be ignored.
	 */
	synchronized int unprotectRtcp(byte[] data, int offset, int length) {
		int authenticated = length - RTCP_TAG;
		int packetLength = authenticated - RTCP_INDEX;
		if (packetLength < RTCP_HEADER) {
			return -1;
		}

		int ssrc = readInt(data, offset + 4);
		int indexField = readInt(data, offset + packetLength);
		long index = indexField & ~RTCP_ENCRYPTED;
		Progress known = _rtcp.get(ssrc);
		Progress progress = known == null ? new Progress() : known;
		if (progress.isRepeated(index)) {
			return -1;
		}

		byte[] tag = _rtcpKeys.authenticate(data, offset, authenticated, null);
		if (!isEqual(tag, RTCP_TAG, data, offset + authenticated)) {
			return -1;
		}

		if (known == null) {
			_rtcp.put(ssrc, progress);
		}
		progress.add(index);

		if ((indexField & RTCP_ENCRYPTED) != 0) {
			_rtcpKeys.crypt(data, offset + RTCP_HEADER, packetLength - RTCP_HEADER, ssrc, index);
		}
		return packetLength;
	}

	/** The length of the RTP header including its extension, or <code>-1</code> for an invalid packet. */
	private static int rtpHeaderLength(byte[] data, int offset, int length) {
		if (length < RTP_HEADER || (data[offset] & 0xC0) != 0x80) {
			return -1;
		}

		int header = RTP_HEADER + 4 * (data[offset] & 0x0F);
		if ((data[offset] & 0x10) != 0) {
			if (length < header + 4) {
				return -1;
			}
			header += 4 + 4 * readShort(data, offset + header + 2);
		}
		return header <= length ? header : -1;
	}

	private static boolean isEqual(byte[] tag, int tagLength, byte[] data, int offset) {
		return MessageDigest.isEqual(Arrays.copyOf(tag, tagLength), Arrays.copyOfRange(data, offset, offset + tagLength));
	}

	private static int readShort(byte[] data, int offset) {
		return (data[offset] & 0xFF) << 8 | (data[offset + 1] & 0xFF);
	}

	private static int readInt(byte[] data, int offset) {
		return readShort(data, offset) << 16 | readShort(data, offset + 2);
	}

	private static void writeInt(byte[] data, int offset, int value) {
		for (int n = 0; n < 4; n++) {
			data[offset + n] = (byte) (value >>> (24 - 8 * n));
		}
	}

	/**
	 * The packets of a single source that have been processed.
	 */
	private static class Progress {

		/** The highest index (sequence number extended to 48 bits) processed so far. */
		long _highest = -1;

		/** Bit <code>n</code> is set, if the packet with index <code>_highest - n</code> was processed. */
		private long _processed;

		/**
		 * The index of a packet with the given sequence number (RFC 3711, section 3.3.1).
		 * 
		 * @return The index next to the highest one, negative if there is none.
		 */
		long estimate(int sequenceNumber) {
			if (_highest < 0) {
				return sequenceNumber;
			}

			long rollOver = _highest >>> 16;
			int last = (int) (_highest & 0xFFFF);
			if (last < 0x8000) {
				if (sequenceNumber - last > 0x8000) {
					rollOver--;
				}
			} else if (last - 0x8000 > sequenceNumber) {
				rollOver++;
			}
			return (rollOver << 16) + sequenceNumber;
		}

		/** Whether the packet was processed before, or is too old to decide that. */
		boolean isRepeated(long index) {
			long age = _highest - index;
			return age >= 0 && (age >= REPLAY_WINDOW || (_processed >>> age & 1) != 0);
		}

		void add(long index) {
			long advance = index - _highest;
			if (advance > 0) {
				_processed = advance >= REPLAY_WINDOW ? 1 : _processed << advance | 1;
				_highest = index;
			} else {
				_processed |= 1L << -advance;
			}
		}
	}

	/**
	 * The keys derived from the master key for either RTP or RTCP (RFC 3711, section 4.3).
	 */
	private static class Keys {

		private final SecretKeySpec _key;

		private final byte[] _salt;

		private final Cipher _cipher;

		private final Mac _mac;

		/**
		 * Creates {@link Keys}.
		 * 
		 * @param label
		 *        The first one of three consecutive labels identifying the derived keys.
		 */
		Keys(SrtpKey masterKey, int label) {
			try {
				_cipher = Cipher.getInstance("AES/CTR/NoPadding");
				_key = new SecretKeySpec(derive(masterKey, label, SrtpKey.KEY_LENGTH), "AES");
				_mac = Mac.getInstance("HmacSHA1");
				_mac.init(new SecretKeySpec(derive(masterKey, label + 1, AUTH_KEY), "HmacSHA1"));
				_salt = derive(masterKey, label + 2, SrtpKey.SALT_LENGTH);
			} catch (GeneralSecurityException ex) {
				throw new IllegalStateException("SRTP algorithms not available.", ex);
			}
		}

		private byte[] derive(SrtpKey masterKey, int label, int length) throws GeneralSecurityException {
			byte[] iv = Arrays.copyOf(masterKey.getSalt(), 16);
			iv[7] ^= label;
			_cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(masterKey.getKey(), "AES"), new IvParameterSpec(iv));
			return _cipher.doFinal(new byte[length]);
		}

		/** Encrypts or decrypts the given data in place. */
		void crypt(byte[] data, int offset, int length, int ssrc, long index) {
			byte[] iv = Arrays.copyOf(_salt, 16);
			for (int n = 0; n < 4; n++) {
				iv[4 + n] ^= (byte) (ssrc >>> (24 - 8 * n));
			}
			for (int n = 0; n < 6; n++) {
				iv[8 + n] ^= (byte) (index >>> (40 - 8 * n));
			}
			try {
				_cipher.init(Cipher.ENCRYPT_MODE, _key, new IvParameterSpec(iv));
				_cipher.doFinal(data, offset, length, data, offset);
			} catch (GeneralSecurityException ex) {
				throw new IllegalStateException("SRTP encryption failed.", ex);
			}
		}

		/**
		 * The authentication code of the given data, followed by the roll-over counter, if given.
		 */
		byte[] authenticate(byte[] data, int offset, int length, Integer rollOver) {
			_mac.update(data, offset, length);
			if (rollOver != null) {
				byte[] suffix = new byte[4];
				writeInt(suffix, 0, rollOver);
				_mac.update(suffix);
			}
			return _mac.doFinal();
		}
	}

}
