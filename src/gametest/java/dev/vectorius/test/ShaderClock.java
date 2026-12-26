/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.test;

/** Real grass moves a fraction of a pixel per frame, which would forgive any vector. */
public final class ShaderClock {
	/** When pictures of different runs are compared it never starts: painted clouds would be somewhere else every time. */
	private static final int NORMAL = Boolean.getBoolean("vectorius.test.quality") || System.getProperty("vectorius.test.middle") != null ? 0 : 1;
	public static volatile int strength = NORMAL;

	private ShaderClock() {
	}
}
