/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.iris;

import dev.vectorius.upscale.GpuTimer;

/**
 * What a shader pack draws or computes at sizes of its own, before the picture: its shadows and, in some packs, the light
 * of the blocks around. It costs the same with any upscaler. Knows nothing of Iris, which may not be there.
 */
public final class FixedCost {
	/** Less than this is not worth telling. */
	private static final double LEAST = 2;
	private static final double LEAST_SHARE = 0.3;

	private static final GpuTimer ALL = new GpuTimer();
	/** Only the calculations, inside of the other. */
	private static final GpuTimer LIGHT = new GpuTimer();

	private FixedCost() {
	}

	public static GpuTimer all() {
		return ALL;
	}

	public static GpuTimer light() {
		return LIGHT;
	}

	public static void setOn(boolean on) {
		ALL.setOn(on);
		LIGHT.setOn(on);
	}

	/** Whether an upscaler can do little because of it, in frames that take this many milliseconds. */
	public static boolean isMuch(double cost, double frame) {
		return cost >= LEAST && cost >= frame * LEAST_SHARE;
	}
}
