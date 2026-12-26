/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.core;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CameraHistoryTest {
	private static CameraFrame camera(double x, double y, double z, float yaw) {
		// Reversed Z, as the game does it: near and far swapped.
		Matrix4f matrix = new Matrix4f().setPerspective(1.2F, 16F / 9F, 2048F, 0.05F, true).rotateY(yaw);
		return new CameraFrame(matrix, x, y, z, 1920, 1080);
	}

	private static Vector3f project(CameraFrame camera, double x, double y, double z) {
		return camera.viewProjection().transformProject(
			new Vector3f((float) (x - camera.x()), (float) (y - camera.y()), (float) (z - camera.z())));
	}

	@Test
	void followsAFixedPointFarFromTheOrigin() {
		// Far enough out that floats alone would be off by whole blocks.
		double ox = 20_000_000.25;
		CameraFrame before = camera(ox, 70, -5, 0.10F);
		CameraFrame now = camera(ox + 0.4, 70.1, -5.3, 0.13F);
		CameraHistory history = new CameraHistory();
		history.push(before);
		history.push(now);

		Vector3f here = project(now, ox + 3, 68, -30);
		Vector4f there = history.currentToPreviousClip(new Matrix4f()).transform(new Vector4f(here, 1));
		Vector3f expected = project(before, ox + 3, 68, -30);
		assertEquals(expected.x, there.x / there.w, 1e-4);
		assertEquals(expected.y, there.y / there.w, 1e-4);
	}

	@Test
	void tellsAShortTeleportFromFlyingFast() {
		CameraHistory history = new CameraHistory();
		double x = 0;
		history.push(camera(x, 0, 0, 0));
		for (double step = 0.1; step < 12; step *= 1.5) {
			history.push(camera(x += step, 0, 0, 0));
			assertTrue(history.isValid(), "flying " + step);
		}
		history.push(camera(x, 0, 0, 0));
		assertTrue(history.isValid(), "stopping");
		history.push(camera(x += 4, 0, 0, 0));
		assertFalse(history.isValid(), "third person");
		history.push(camera(x, 0, 0, 0));
		assertTrue(history.isValid(), "after it");
	}

	@Test
	void dropsHistoryOnTeleportResizeAndReset() {
		CameraHistory history = new CameraHistory();
		history.push(camera(0, 0, 0, 0));
		assertFalse(history.isValid());
		history.push(camera(1, 0, 0, 0));
		assertTrue(history.isValid());
		history.push(camera(500, 0, 0, 0));
		assertFalse(history.isValid());
		history.push(new CameraFrame(new Matrix4f(), 500, 0, 0, 1280, 720));
		assertFalse(history.isValid());
		history.reset();
		assertFalse(history.isValid());
	}
}
