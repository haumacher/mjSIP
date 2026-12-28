/*
 * Copyright (c) 2023 Bernhard Haumacher et al. All Rights Reserved.
 */
package org.mjsip.sip.call;

import org.slf4j.LoggerFactory;

/**
 * Represents the contents of a <code>application/dtmf-relay</code> info message.
 *
 * @author <a href="mailto:haui@haumacher.de">Bernhard Haumacher</a>
 */
public class DTMFInfo {

	private static final int DEFAULT_DURATION = 100;

	private static final org.slf4j.Logger LOG = LoggerFactory.getLogger(DTMFInfo.class);

	/**
	 * Creates a DTMFInfo from a <code>application/dtmf-relay</code> key/value pair message.
	 * 
	 * @return The parsed information, its {@link #getSignal() signal} is <code>null</code>, if the
	 *         message does not contain one.
	 */
	public static DTMFInfo parse(String body) {
		String signal = null;
		int duration = DEFAULT_DURATION;

		// Note: The last line is not necessarily terminated.
		for (String line : body.split("[\\r\\n]+")) {
			int sepIndex = line.indexOf('=');
			if (sepIndex < 0) {
				continue;
			}

			String key = line.substring(0, sepIndex).trim();
			String value = line.substring(sepIndex + 1).trim();
			if (key.equalsIgnoreCase("Signal")) {
				signal = value;
			} else if (key.equalsIgnoreCase("Duration")) {
				try {
					duration = Integer.parseInt(value);
				} catch (NumberFormatException ex) {
					LOG.warn("Ignoring invalid DTMF duration: {}", value);
				}
			}
		}

		return new DTMFInfo(signal, duration);
	}

	private final String _signal;

	private final int _duration;

	/**
	 * Creates a {@link DTMFInfo}.
	 *
	 * @param signal
	 *        See {@link #getSignal()}.
	 */
	public DTMFInfo(String signal) {
		this(signal, DEFAULT_DURATION);
	}

	/**
	 * Creates a {@link DTMFInfo}.
	 * 
	 * @param signal
	 *        See {@link #getSignal()}.
	 * @param duration
	 *        See {@link #getDuration()}.
	 */
	public DTMFInfo(String signal, int duration) {
		_signal = signal;
		_duration = duration;
	}

	/**
	 * The key pressed.
	 */
	public String getSignal() {
		return _signal;
	}

	/**
	 * The duration of the key press.
	 */
	public int getDuration() {
		return _duration;
	}

	@Override
	public String toString() {
		return "signal=" + _signal + ", duration=" + _duration;
	}

}
