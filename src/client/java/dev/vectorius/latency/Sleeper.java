/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.latency;

import java.util.concurrent.locks.LockSupport;

/** Waits until an exact moment. One for each thread. */
public final class Sleeper {
	/** Sleeping is not exact, so the last bit is spent awake. */
	private static final long AWAKE = 500_000;
	private static final long MOST_LATE = 2_000_000;

	private long usualLate;

	/** @param target in the time of {@link System#nanoTime} */
	public void until(long target) {
		long left;
		while ((left = target - System.nanoTime()) > 0) {
			long asleep = left - AWAKE - usualLate;
			if (asleep > 0) {
				long before = System.nanoTime();
				LockSupport.parkNanos(asleep);
				long late = Math.clamp(System.nanoTime() - before - asleep, 0, MOST_LATE);
				usualLate += (late - usualLate) / 8;
			} else {
				Thread.onSpinWait();
			}
		}
	}
}
