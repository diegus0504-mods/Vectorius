/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius;

import dev.vectorius.compat.dh.LodDepth;
import dev.vectorius.frames.FrameGeneration;
import dev.vectorius.gui.Panel;
import dev.vectorius.latency.LowLatency;
import dev.vectorius.motion.MotionTracker;
import dev.vectorius.render.VelocityRenderer;
import dev.vectorius.upscale.Upscaler;

public final class Vectorius {
	private static final VelocityRenderer RENDERER = new VelocityRenderer();

	private static final Upscaler UPSCALER = new Upscaler();

	private static final FrameGeneration FRAMES = new FrameGeneration();

	private static final LowLatency LATENCY = new LowLatency();

	private static final Panel PANEL = new Panel();

	private static final MotionTracker MOTION = new MotionTracker();

	/** The hand has its own camera, and may be drawn during the level or after it. */
	private static final MotionTracker HAND_MOTION = new MotionTracker();

	public static MotionTracker motion() {
		return MOTION;
	}

	public static MotionTracker handMotion() {
		return HAND_MOTION;
	}

	/** The tracker the geometry being built right now belongs to. */
	public static MotionTracker activeMotion() {
		return HAND_MOTION.isTracking() ? HAND_MOTION : MOTION;
	}

	public static VelocityRenderer renderer() {
		return RENDERER;
	}

	public static Upscaler upscaler() {
		return UPSCALER;
	}

	public static FrameGeneration frames() {
		return FRAMES;
	}

	public static LowLatency latency() {
		return LATENCY;
	}

	public static Panel panel() {
		return PANEL;
	}

	/** Called once, by whatever starts the mod in each mod loader. */
	static void start() {
		LodDepth.init();
	}
}
