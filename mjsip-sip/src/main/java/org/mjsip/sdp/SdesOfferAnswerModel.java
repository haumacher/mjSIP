/*
 * Copyright (C) 2010 Luca Veltri - University of Parma - Italy
 * 
 * This file is part of MjSip (http://www.mjsip.org)
 * 
 * MjSip is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2 of the License, or
 * (at your option) any later version.
 * 
 * MjSip is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 * 
 * You should have received a copy of the GNU General Public License
 * along with MjSip; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place, Suite 330, Boston, MA  02111-1307  USA
 * 
 * Author(s):
 * Luca Veltri (luca.veltri@unipr.it)
 */

package org.mjsip.sdp;



import java.util.regex.Pattern;

import org.mjsip.rtp.SrtpKey;
import org.mjsip.sdp.field.CryptoAttributeField;



/** Class SdecsOfferAnswerModel collects some static methods for managing SDP materials
  * in accord to RFC3264 "An Offer/Answer Model with the Session Description Protocol (SDP)"
  * and RFC4568 "Session Description Protocol (SDP) Security Descriptions for Media Streams".
  * <p>
  * In particular RFC4568 defines how a master key and a cryptographic context can be negotiated
  * between two parties for using for secure the transport of unicast media streams,
  * for example through the use of the Secure Real-time Transport Protocol (SRTP).
  */
public class SdesOfferAnswerModel /*extends OfferAnswerModel*/ {
	
	/**
	 * The transport of a media encrypted with a key exchanged in the SDP.
	 */
	public static final String SECURE_TRANSPORT = "RTP/SAVP";

	private static final Pattern KEY_PATTERN = Pattern.compile("(inline:)[^|;\\s]+", Pattern.CASE_INSENSITIVE);

	/**
	 * Whether the media is encrypted, no matter whether the encryption is supported.
	 */
	public static boolean isSecure(MediaDescriptor media) {
		return media.getMediaField().getTransport().toUpperCase().contains("SAVP");
	}

	/**
	 * Selects the first <code>crypto</code> attribute of the offer that is supported and uses the
	 * algorithms of one of the local <code>crypto</code> attributes (RFC 4568).
	 * 
	 * @return The attribute to answer with the local key and the tag of the offer, or <code>null</code>, if
	 *         there is no match.
	 */
	public static CryptoAttributeField matchCrypto(MediaDescriptor local, MediaDescriptor remote) {
		if (!remote.getMediaField().getTransport().equalsIgnoreCase(SECURE_TRANSPORT)) {
			// Other variants require features that are not supported, e.g. a key exchange with DTLS.
			return null;
		}
		for (AttributeField remoteAttribute : remote.getAttributes("crypto")) {
			CryptoAttributeField remoteCrypto = new CryptoAttributeField(remoteAttribute);
			SrtpKey remoteKey = SrtpKey.parse(remoteCrypto);
			if (remoteKey == null) {
				continue;
			}
			for (AttributeField localAttribute : local.getAttributes("crypto")) {
				SrtpKey localKey = SrtpKey.parse(new CryptoAttributeField(localAttribute));
				if (localKey != null && localKey.getSuite() == remoteKey.getSuite()) {
					return localKey.toAttribute(remoteCrypto.getTag());
				}
			}
		}
		return null;
	}

	/**
	 * Replaces the keys in the given message or description, when it is written to the log.
	 */
	public static Object withoutKeys(Object message) {
		return new Object() {
			@Override
			public String toString() {
				return KEY_PATTERN.matcher(String.valueOf(message)).replaceAll("$1***");
			}
		};
	}

	/**
	 * The key in the <code>crypto</code> attribute with the given tag.
	 * 
	 * @return <code>null</code>, if there is no such attribute.
	 */
	public static SrtpKey getKey(MediaDescriptor media, int tag) {
		for (AttributeField attribute : media.getAttributes("crypto")) {
			CryptoAttributeField crypto = new CryptoAttributeField(attribute);
			if (crypto.getTag() == tag) {
				return SrtpKey.parse(crypto);
			}
		}
		return null;
	}

}
