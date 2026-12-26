/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.motion;

import org.jspecify.annotations.Nullable;

import java.util.List;

/** Remembers which particle each quad came from. */
public interface ParticleTracks {
	/** One track per quad, in the order the quads are written. Quads nobody claims have none. */
	List<@Nullable Track> vectorius$tracks(Object layer);

	interface Holder {
		@Nullable Track vectorius$track();

		void vectorius$setTrack(Track track);
	}

	/** The particle being extracted right now. */
	final class Current {
		private static @Nullable Holder particle;
		private static @Nullable Track last;

		private Current() {
		}

		public static void set(@Nullable Holder holder) {
			particle = holder;
			last = null;
		}

		public static @Nullable Track next() {
			if (particle == null) {
				return null;
			}
			Track track = last == null ? particle.vectorius$track() : last.next;
			if (track == null) {
				track = new Track();
				if (last == null) {
					particle.vectorius$setTrack(track);
				} else {
					last.next = track;
				}
			}
			last = track;
			return track;
		}
	}
}
