/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.core;

import org.joml.Matrix3d;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.joml.Vector3d;
import org.joml.Vector4d;

/**
 * Shader packs paint their clouds on the sky and tell nobody where they are. But whatever they do, a layer of clouds
 * seen from below moves like a flat sheet, and three numbers say how: how high it is and the wind in two directions.
 * This finds them by looking at how the picture of the sky moved, a little better with every frame.
 */
public final class CloudSheet {
	public static final int TILES_X = 64;
	public static final int TILES_Y = 36;
	/** Of the 36 samples of a tile. */
	private static final double ENOUGH_SAMPLES = 16;
	/** Difference in brightness that rounding and noise explain. */
	private static final double NOISE = 0.004;
	/** A second or two to forget: enough frames to look through the noise. */
	private static final double MEMORY = 0.992;
	/** Closer than this it is no longer a sheet far above but fog around the camera. */
	private static final double CLOSEST = 24;
	/** Wind per second over height: 15 blocks per second just 100 blocks above. */
	private static final double STRONGEST = 0.15;

	/**
	 * What one frame was compared with.
	 *
	 * @param guess the state its picture was shifted by
	 * @param moved of the camera, in blocks
	 * @param toDirection clip space -> direction, without where the camera is
	 * @param toOld direction -> clip space of the older frame it was compared with
	 */
	public record Frame(Vector3d guess, Vector3d moved, double seconds, double cameraY, Matrix4d toDirection, Matrix4d toOld, int width, int height) {
	}

	/** x: one over the height above the camera, yz: wind in blocks per second, over the same height. */
	private final Vector3d state = new Vector3d();
	private final Matrix3d certainty = new Matrix3d().zero();
	/** Scratch space for the visible tiles, reused by successive readbacks. */
	private final double[][] fits = new double[TILES_X * TILES_Y][12];
	private double cameraY;

	public void reset() {
		state.zero();
		certainty.zero();
	}

	/** Blocks above the camera; infinite until something shows that it moves. */
	public double height() {
		return 1 / state.x;
	}

	public Vector3d wind() {
		return new Vector3d(state.y, 0, state.z).div(state.x);
	}

	/** One over the height above the camera, and the wind over the same height. */
	public Vector3d state() {
		return new Vector3d(state);
	}

	/** Whether the height is known within a few percent. */
	public boolean isCertain() {
		return certainty.m00 * state.x * state.x > 400;
	}

	/** Before a frame is compared: the sheet stays where it is when the camera climbs. */
	public Vector3d climb(double y) {
		follow(state, y - cameraY);
		cameraY = y;
		return new Vector3d(state);
	}

	/** Only ever above: with the camera over the clouds the sky has none. */
	private static void follow(Vector3d state, double climbed) {
		double left = 1 - state.x * climbed;
		if (left < 0.2) {
			state.zero();
			return;
		}
		state.div(left);
		state.x = Math.clamp(state.x, 0, 1 / CLOSEST);
		double wind = Math.hypot(state.y, state.z);
		if (wind > STRONGEST) {
			state.y *= STRONGEST / wind;
			state.z *= STRONGEST / wind;
		}
	}

	/** How far the camera moved under the sheet, over how high that is. */
	public static Vector3d drift(Vector3d state, Vector3d moved, double seconds) {
		return new Vector3d(moved).mul(state.x).sub(state.y * seconds, 0, state.z * seconds);
	}

	/** Where something in the sky was, in pixels. */
	static boolean project(Frame frame, Vector3d direction, Vector3d drift, double[] result) {
		double up = Math.max(direction.y, 0);
		Vector4d clip = frame.toOld.transform(new Vector4d(direction.x + up * drift.x, direction.y + up * drift.y, direction.z + up * drift.z, 0));
		if (clip.w <= 0) {
			return false;
		}
		result[0] = (clip.x / clip.w * 0.5 + 0.5) * frame.width;
		result[1] = (clip.y / clip.w * 0.5 + 0.5) * frame.height;
		return true;
	}

	/** @param sums three times four numbers for each tile, as sky_flow writes them */
	public void learn(Frame frame, float[] sums) {
		int tiles = TILES_X * TILES_Y;
		// Per tile: the fit without its average, and how the position there answers to each of the three numbers.
		Vector3d drift = drift(frame.guess, frame.moved, frame.seconds);
		double[] here = new double[2];
		double[] there = new double[2];
		int used = 0;
		for (int i = 0; i < tiles; i++) {
			int at = i * 12;
			double samples = sums[at + 3];
			if (samples < ENOUGH_SAMPLES) {
				continue;
			}
			double x = (i % TILES_X + 0.5) / TILES_X * 2 - 1;
			double y = ((double) (i / TILES_X) + 0.5) / TILES_Y * 2 - 1;
			Vector4d far = frame.toDirection.transform(new Vector4d(x, y, 0, 1));
			Vector3d direction = new Vector3d(far.x, far.y, far.z).normalize();
			if (direction.y < 0.02 || !project(frame, direction, drift, here)) {
				continue;
			}
			double[] fit = fits[used];
			double meanX = sums[at + 8] / samples;
			double meanY = sums[at + 9] / samples;
			double meanT = sums[at + 10] / samples;
			fit[0] = sums[at] / samples - meanX * meanX;
			fit[1] = sums[at + 1] / samples - meanX * meanY;
			fit[2] = sums[at + 2] / samples - meanY * meanY;
			fit[3] = sums[at + 4] / samples - meanX * meanT;
			fit[4] = sums[at + 5] / samples - meanY * meanT;
			fit[5] = sums[at + 6] / samples - meanT * meanT;
			boolean visible = true;
			for (int axis = 0; axis < 3; axis++) {
				double step = 1e-4;
				Vector3d moved = new Vector3d(drift);
				moved.setComponent(axis, moved.get(axis) + step);
				visible &= project(frame, direction, moved, there);
				fit[6 + axis] = (there[0] - here[0]) / step;
				fit[9 + axis] = (there[1] - here[1]) / step;
			}
			if (!visible) {
				continue;
			}
			// From the drift to the height and the wind.
			for (int row = 6; row <= 9; row += 3) {
				double dx = fit[row];
				double dy = fit[row + 1];
				double dz = fit[row + 2];
				fit[row] = dx * frame.moved.x + dy * frame.moved.y + dz * frame.moved.z;
				fit[row + 1] = -dx * frame.seconds;
				fit[row + 2] = -dz * frame.seconds;
			}
			used++;
		}
		certainty.scale(MEMORY);
		if (used < 8) {
			return;
		}

		// The sun does not move like the clouds, and neither do reflections or rain: what does not fit counts less.
		Vector3d guess = new Vector3d(frame.guess);
		follow(guess, cameraY - frame.cameraY);
		Vector3d best = new Vector3d(state);
		Matrix3d information = new Matrix3d();
		Vector3d pull = new Vector3d();
		for (int round = 0; round < 4; round++) {
			information.zero();
			pull.zero();
			Vector3d off = new Vector3d(best).sub(guess);
			for (int i = 0; i < used; i++) {
				double[] f = fits[i];
				double u = f[6] * off.x + f[7] * off.y + f[8] * off.z;
				double v = f[9] * off.x + f[10] * off.y + f[11] * off.z;
				double left = Math.max(0, f[5] - 2 * (u * f[3] + v * f[4]) + u * u * f[0] + 2 * u * v * f[1] + v * v * f[2]);
				double weight = 1 / (NOISE * NOISE + left);
				accumulate(information, pull, f, weight);
			}
			// What is already known, and next to nothing for what never showed.
			Matrix3d all = new Matrix3d(certainty).add(information);
			all.m00 += 1e2;
			all.m11 += 1e2;
			all.m22 += 1e2;
			Vector3d change = information.transform(new Vector3d(guess).sub(state)).add(pull);
			all.invert().transform(change);
			best.set(state).add(change);
		}
		if (!best.isFinite()) {
			reset();
			return;
		}
		state.set(best);
		follow(state, 0);
		certainty.add(information);
	}

	/** Each column uses the same two products for all three rows. JOML indexes columns first. */
	private static void accumulate(Matrix3d information, Vector3d pull, double[] f, double weight) {
		pull.x += weight * (f[6] * f[3] + f[9] * f[4]);
		pull.y += weight * (f[7] * f[3] + f[10] * f[4]);
		pull.z += weight * (f[8] * f[3] + f[11] * f[4]);

		double x0 = f[0] * f[6] + f[1] * f[9];
		double y0 = f[1] * f[6] + f[2] * f[9];
		information.m00 += weight * (f[6] * x0 + f[9] * y0);
		information.m01 += weight * (f[7] * x0 + f[10] * y0);
		information.m02 += weight * (f[8] * x0 + f[11] * y0);

		double x1 = f[0] * f[7] + f[1] * f[10];
		double y1 = f[1] * f[7] + f[2] * f[10];
		information.m10 += weight * (f[6] * x1 + f[9] * y1);
		information.m11 += weight * (f[7] * x1 + f[10] * y1);
		information.m12 += weight * (f[8] * x1 + f[11] * y1);

		double x2 = f[0] * f[8] + f[1] * f[11];
		double y2 = f[1] * f[8] + f[2] * f[11];
		information.m20 += weight * (f[6] * x2 + f[9] * y2);
		information.m21 += weight * (f[7] * x2 + f[10] * y2);
		information.m22 += weight * (f[8] * x2 + f[11] * y2);
	}

	/** For the shaders, which take the same matrices. */
	public static Matrix4f single(Matrix4d matrix) {
		return new Matrix4f(matrix);
	}
}
