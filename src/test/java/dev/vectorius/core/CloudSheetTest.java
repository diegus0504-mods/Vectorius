/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.core;

import org.joml.Matrix4d;
import org.joml.Vector3d;
import org.joml.Vector4d;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CloudSheetTest {
	private static final int WIDTH = 1920;
	private static final int HEIGHT = 1080;
	private final Random random = new Random(5);

	/** Sums as the shader would write them for a sheet at {@code height} with this wind, and a sun that stands still. */
	private float[] look(CloudSheet.Frame frame, double height, Vector3d wind, boolean clouds) {
		float[] sums = new float[CloudSheet.TILES_X * CloudSheet.TILES_Y * 12];
		Vector3d guessed = CloudSheet.drift(frame.guess(), frame.moved(), frame.seconds());
		double above = height - frame.cameraY();
		Vector3d real = CloudSheet.drift(new Vector3d(1 / above, wind.x / above, wind.z / above), frame.moved(), frame.seconds());
		double[] expected = new double[2];
		double[] shown = new double[2];
		for (int i = 0; i < CloudSheet.TILES_X * CloudSheet.TILES_Y; i++) {
			int column = i % CloudSheet.TILES_X;
			int row = i / CloudSheet.TILES_X;
			Vector4d far = frame.toDirection().transform(new Vector4d((column + 0.5) / CloudSheet.TILES_X * 2 - 1, (row + 0.5) / CloudSheet.TILES_Y * 2 - 1, 0, 1));
			Vector3d direction = new Vector3d(far.x, far.y, far.z).normalize();
			if (direction.y < 0) {
				continue;
			}
			boolean sun = column > 50 && row > 25;
			CloudSheet.project(frame, direction, guessed, expected);
			CloudSheet.project(frame, direction, sun || !clouds ? new Vector3d() : real, shown);
			double[] sum = new double[12];
			for (int s = 0; s < 36; s++) {
				double x = random.nextGaussian() * (clouds || sun ? 0.02 : 0.0002);
				double y = random.nextGaussian() * (clouds || sun ? 0.02 : 0.0002);
				double t = x * (shown[0] - expected[0]) + y * (shown[1] - expected[1]) + random.nextGaussian() * 0.002 + 0.01;
				double[] add = {x * x, x * y, y * y, 1, x * t, y * t, t * t, 0, x, y, t, 0};
				for (int k = 0; k < 12; k++) {
					sum[k] += add[k];
				}
			}
			for (int k = 0; k < 12; k++) {
				sums[i * 12 + k] = (float) sum[k];
			}
		}
		return sums;
	}

	private CloudSheet watch(double height, Vector3d wind, boolean clouds, int frames, Vector3d step) {
		CloudSheet sheet = new CloudSheet();
		Matrix4d camera = new Matrix4d().perspective(Math.toRadians(70), 16 / 9.0, 0.05, 1000).rotateX(Math.toRadians(-25));
		Vector3d at = new Vector3d(0, 80, 0);
		for (int i = 0; i < frames; i++) {
			// At one speed nothing tells the wind from the height.
			Vector3d moved = new Vector3d(step).mul(i / 10 % 2 == 0 ? 1 : 0.2);
			at.add(moved);
			CloudSheet.Frame frame = new CloudSheet.Frame(sheet.climb(at.y), moved, 0.016, at.y, new Matrix4d(camera).invert(), camera, WIDTH, HEIGHT);
			sheet.learn(frame, look(frame, height, wind, clouds));
		}
		return sheet;
	}

	@Test
	void findsHeightAndWind() {
		CloudSheet sheet = watch(200, new Vector3d(3, 0, -1), true, 60, new Vector3d(0.1, 0, 0.1));
		assertEquals(120, sheet.height(), 4);
		assertTrue(sheet.isCertain());
		assertEquals(3, sheet.wind().x, 0.4);
		assertEquals(-1, sheet.wind().z, 0.4);
	}

	@Test
	void keepsHeightWhileClimbing() {
		CloudSheet sheet = watch(300, new Vector3d(2, 0, 0), true, 100, new Vector3d(0.1, 0.4, 0));
		assertEquals(196, sheet.height(), 8);
	}

	@Test
	void leavesAnEmptySkyWhereItIs() {
		CloudSheet sheet = watch(200, new Vector3d(), false, 60, new Vector3d(0.1, 0, 0.1));
		assertTrue(sheet.height() > 1000, "found clouds " + sheet.height() + " blocks above");
	}
}
