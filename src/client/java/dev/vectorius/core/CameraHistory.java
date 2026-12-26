/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.core;

import org.joml.Matrix4d;
import org.joml.Matrix4f;

/** Remembers the previous camera and relates its clip space to the current one. */
public final class CameraHistory {
	/** Moving further than this in one frame is a teleport, and nothing on screen has a history. */
	private static final double MAX_STEP = 32.0;
	/** So is moving further than this when the frame before moved far less: flying fast speeds up little by little. */
	private static final double MAX_SUDDEN_STEP = 2.0;
	private static final double SUDDEN = 3.0;

	private CameraFrame previous;
	private CameraFrame current;
	private double step;
	private boolean jumped;

	public void push(CameraFrame frame) {
		previous = current;
		current = frame;
		double before = step;
		step = previous == null ? 0 : Math.sqrt(square(frame.x() - previous.x()) + square(frame.y() - previous.y()) + square(frame.z() - previous.z()));
		jumped = step > MAX_STEP || step > MAX_SUDDEN_STEP && step > SUDDEN * before;
	}

	private static double square(double value) {
		return value * value;
	}

	public void reset() {
		previous = null;
		current = null;
		step = 0;
	}

	public boolean isValid() {
		return previous != null && !jumped && previous.width() == current.width() && previous.height() == current.height();
	}

	public CameraFrame current() {
		return current;
	}

	/** The current camera again when there is no usable past. */
	public CameraFrame previousOrCurrent() {
		return isValid() ? previous : current;
	}

	/**
	 * Built in double precision: with a far reversed-Z projection the inverse loses enough bits in
	 * floats to make a still image shimmer.
	 */
	public Matrix4f currentToPreviousClip(Matrix4f dest) {
		if (!isValid()) {
			return dest.identity();
		}
		return dest.set(new Matrix4d(previous.viewProjection())
			.translate(current.x() - previous.x(), current.y() - previous.y(), current.z() - previous.z())
			.mul(new Matrix4d(current.viewProjection()).invert()));
	}
}
