/*
 * Copyright (c) 2023 Bernhard Haumacher et al. All Rights Reserved.
 */
package org.mjsip.ua.streamer;

import java.util.concurrent.Executor;

import org.mjsip.media.FlowSpec;
import org.mjsip.media.MediaStreamer;

/**
 * Factory for {@link MediaStreamer}s.
 *
 * @see DispatchingStreamerFactory#addFactory(String, StreamerFactory)
 */
public interface StreamerFactory {

	/** 
	 * Creates a {@link MediaStreamer} for the given flow.
	 * @param executor TODO
	 */
	MediaStreamer createMediaStreamer(Executor executor, FlowSpec flow_spec);

	/**
	 * Whether the streamers created for the given media type use the encryption given in
	 * {@link FlowSpec#getSrtp()}.
	 * 
	 * <p>
	 * Otherwise, encrypted media is neither offered nor accepted.
	 * </p>
	 * 
	 * @param mediaType
	 *        See {@link FlowSpec#getMediaType()}.
	 */
	default boolean supportsSrtp(String mediaType) {
		return false;
	}

}
