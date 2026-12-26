/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.latency;

/** Decides when the next frame should begin out of how the last ones went. All times are those of {@link System#nanoTime}. */
interface FramePacer {
	/**
	 * Once for every frame, right before {@link #begin}.
	 *
	 * @return when it should begin, which may have passed already
	 */
	long target(long frame, long now);

	/** @param time when it began: the target if that was waited for, even if the computer woke up late */
	void begin(long frame, long target, long time);

	/**
	 * In order, some frames after they began.
	 *
	 * @param submitted when the card was given its work
	 * @param done      when the card was done with it
	 */
	void end(long frame, long submitted, long done);

	/** Time spent blocked waiting for a swapchain image in the current frame, in nanoseconds. */
	default void acquired(long waitNanos) {
	}
}
