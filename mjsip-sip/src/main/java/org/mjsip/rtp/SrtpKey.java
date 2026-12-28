/*
 * Copyright (c) 2026 Bernhard Haumacher et al. All Rights Reserved.
 */
package org.mjsip.rtp;

import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.Vector;

import org.mjsip.sdp.field.CryptoAttributeField;
import org.mjsip.sdp.field.KeyParam;

/**
 * Master key protecting the packets sent by one party of a SRTP session (RFC 3711).
 * 
 * <p>
 * The key is exchanged in the <code>a=crypto</code> attribute of a media description (RFC 4568). Since
 * it is transmitted in clear text, the signaling must be encrypted to keep the media confidential.
 * </p>
 */
public final class SrtpKey {

	/**
	 * The algorithms protecting the packets.
	 */
	public enum Suite {

		/** AES in counter mode, RTP packets with an authentication tag of 80 bits. */
		AES_CM_128_HMAC_SHA1_80(CryptoAttributeField.CRYPTO_AES_CM_128_HMAC_SHA1_80, 10),

		/** AES in counter mode, RTP packets with an authentication tag of 32 bits. */
		AES_CM_128_HMAC_SHA1_32(CryptoAttributeField.CRYPTO_AES_CM_128_HMAC_SHA1_32, 4);

		private final String _name;

		private final int _rtpTagLength;

		Suite(String name, int rtpTagLength) {
			_name = name;
			_rtpTagLength = rtpTagLength;
		}

		/** The name used in the <code>a=crypto</code> attribute. */
		public String getName() {
			return _name;
		}

		/** The number of bytes added to a RTP packet for its authentication. */
		int getRtpTagLength() {
			return _rtpTagLength;
		}
	}

	/** Length of the encryption key in bytes. */
	static final int KEY_LENGTH = 16;

	/** Length of the salt in bytes. */
	static final int SALT_LENGTH = 14;

	private static final String INLINE = "inline";

	private static final SecureRandom RANDOM = new SecureRandom();

	private final Suite _suite;

	private final byte[] _keySalt;

	/**
	 * Creates a {@link SrtpKey}.
	 *
	 * @param suite
	 *        The algorithms to use.
	 * @param keySalt
	 *        The key of 16 bytes followed by the salt of 14 bytes.
	 */
	public SrtpKey(Suite suite, byte[] keySalt) {
		if (keySalt.length != KEY_LENGTH + SALT_LENGTH) {
			throw new IllegalArgumentException("Invalid SRTP key length: " + keySalt.length);
		}
		_suite = suite;
		_keySalt = keySalt.clone();
	}

	/**
	 * Creates a new random key.
	 * 
	 * <p>
	 * A key must be used for a single media stream only.
	 * </p>
	 */
	public static SrtpKey generate(Suite suite) {
		byte[] keySalt = new byte[KEY_LENGTH + SALT_LENGTH];
		RANDOM.nextBytes(keySalt);
		return new SrtpKey(suite, keySalt);
	}

	/**
	 * Reads the key from a <code>a=crypto</code> attribute.
	 * 
	 * @return The key, or <code>null</code>, if the attribute is invalid or requires features that are not
	 *         supported. These are other algorithms, multiple keys (identified by a MKI), and all
	 *         mandatory session parameters.
	 */
	public static SrtpKey parse(CryptoAttributeField crypto) {
		Suite suite = suite(crypto.getCryptoSuite());
		if (suite == null) {
			return null;
		}

		Vector<?> sessionParams = crypto.getSessionParams();
		if (sessionParams != null) {
			for (Object param : sessionParams) {
				// Note: The window size is a hint, and parameters starting with "-" are optional.
				String name = param.toString();
				if (!name.isEmpty() && !name.startsWith("-") && !name.startsWith("WSH=")) {
					return null;
				}
			}
		}

		Vector<?> keyParams = crypto.getKeyParams();
		if (keyParams == null || keyParams.size() != 1) {
			return null;
		}

		KeyParam keyParam = (KeyParam) keyParams.get(0);
		if (!INLINE.equalsIgnoreCase(keyParam.getKeyMethod())) {
			return null;
		}

		// The key is followed by an optional lifetime and an optional MKI, e.g. "...|2^20|1:4".
		String[] parts = keyParam.getKeyInfo().split("\\|");
		for (int n = 1; n < parts.length; n++) {
			if (parts[n].indexOf(':') >= 0) {
				return null;
			}
		}

		byte[] keySalt;
		try {
			keySalt = Base64.getDecoder().decode(parts[0]);
		} catch (IllegalArgumentException ex) {
			return null;
		}
		return keySalt.length == KEY_LENGTH + SALT_LENGTH ? new SrtpKey(suite, keySalt) : null;
	}

	private static Suite suite(String name) {
		for (Suite suite : Suite.values()) {
			if (suite.getName().equalsIgnoreCase(name)) {
				return suite;
			}
		}
		return null;
	}

	/**
	 * Creates the <code>a=crypto</code> attribute transmitting this key.
	 * 
	 * @param tag
	 *        The number identifying the attribute in the media description.
	 */
	public CryptoAttributeField toAttribute(int tag) {
		return new CryptoAttributeField(tag, _suite.getName(), INLINE + ":" + Base64.getEncoder().encodeToString(_keySalt));
	}

	/** The algorithms to use. */
	public Suite getSuite() {
		return _suite;
	}

	byte[] getKey() {
		return Arrays.copyOf(_keySalt, KEY_LENGTH);
	}

	byte[] getSalt() {
		return Arrays.copyOfRange(_keySalt, KEY_LENGTH, KEY_LENGTH + SALT_LENGTH);
	}

	@Override
	public int hashCode() {
		return Arrays.hashCode(_keySalt);
	}

	@Override
	public boolean equals(Object obj) {
		return obj instanceof SrtpKey && ((SrtpKey) obj)._suite == _suite && Arrays.equals(((SrtpKey) obj)._keySalt, _keySalt);
	}

	/** The key itself must not appear in the log. */
	@Override
	public String toString() {
		return _suite.getName();
	}

}
