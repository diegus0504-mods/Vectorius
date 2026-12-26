/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.test;

/** Real clouds drift a hundredth of a block per frame, which would forgive any vector. */
public final class Wind {
	public static volatile int strength = 1;

	/** More in one frame looks like a clock being set, which nobody follows. A slow frame would get there. */
	private static final double LONGEST_STEP = 390;

	private static double before;
	private static double clock;

	private Wind() {
	}

	/** The clock of the clouds, for the one of the game. */
	public static double clock(double ticks) {
		clock += Math.clamp((ticks - before) * strength, 0, LONGEST_STEP);
		before = ticks;
		return clock;
	}
}
