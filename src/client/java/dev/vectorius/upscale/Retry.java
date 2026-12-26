/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.upscale;

/**
 * When to try again what failed. The libraries sometimes cannot start for a reason that passes, such as the pictures of
 * the old size still taking the memory of the card just after the window grew.
 */
public final class Retry {
	private static final int TRIES = 3;
	private static final long WAIT = 3_000_000_000L;

	private int failures;
	private boolean waiting;
	private long since;

	/** It has failed. Each time it waits longer, and in the end it gives up. */
	public void failed(long now) {
		waiting = ++failures < TRIES;
		since = now;
	}

	/** Whether to try again now. Says so only once. */
	public boolean isDue(long now) {
		if (!waiting || now - since < WAIT * failures) {
			return false;
		}
		waiting = false;
		return true;
	}

	/** Something changed that may make it work. */
	public void reset() {
		failures = 0;
		waiting = false;
	}
}
