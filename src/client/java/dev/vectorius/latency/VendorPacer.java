/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.latency;

/** One of the driver: it is told what the game is doing, and makes it wait by itself. */
public interface VendorPacer {
	/** Right before reading the mouse and the keyboard. This is where it waits. */
	void beforeInput(long frame);

	/** All was read and moved, and drawing begins. */
	default void beforeRendering(long frame) {
	}

	/** The card was given all of its work. */
	default void submitted(long frame) {
	}

	/** Only when the game shows its pictures through Vulkan. */
	void beforePresent(long frame);

	default void afterPresent(long frame) {
	}

	/** From here on the driver goes back to what it did. */
	void stop();
}
