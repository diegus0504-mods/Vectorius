/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.upscale;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/** How far a frame was moved, in render pixels and towards positive texture coordinates. Less than half a pixel. */
public record Jitter(float x, float y, int width, int height) {
	public static final Jitter NONE = new Jitter(0, 0, 1, 1);

	/** The sequence FSR recommends: Halton 2 and 3, longer the more pixels there are to fill. */
	public static Jitter of(int frame, float ratio, int width, int height) {
		int phases = Math.round(8 * ratio * ratio);
		int index = frame % phases + 1;
		return new Jitter(halton(index, 2) - 0.5F, halton(index, 3) - 0.5F, width, height);
	}

	private static float halton(int index, int base) {
		float fraction = 1;
		float result = 0;
		for (int i = index; i > 0; i /= base) {
			fraction /= base;
			result += fraction * (i % base);
		}
		return result;
	}

	public float u() {
		return x / width;
	}

	public float v() {
		return y / height;
	}

	/** Moves whatever {@code toClip} puts on the screen. */
	public Matrix4f apply(Matrix4fc toClip, Matrix4f dest) {
		return new Matrix4f().translation(2 * u(), 2 * v(), 0).mul(toClip, dest);
	}

	/** Same, for a matrix that takes clip space instead of making it. */
	public Matrix4f unapply(Matrix4fc fromClip, Matrix4f dest) {
		return fromClip.mul(new Matrix4f().translation(-2 * u(), -2 * v(), 0), dest);
	}
}
