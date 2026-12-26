/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.dh;

import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Where the clouds of Distant Horizons are. They are layers of boxes far above the highest block there can be,
 * and each layer slides as a whole, so the height is enough to tell which one a pixel shows.
 */
public final class LodClouds {
	/** How tall the boxes are. */
	public static final int THICKNESS = 32;
	public static final int MAX_LAYERS = 3;
	/** The sheets are put back around the camera now and then, by the length of the whole pattern. */
	private static final double MAX_STEP = 16;

	/** @param x how far it slid since the last frame */
	public record Layer(double bottom, double x, double z) {
	}

	private Map<Long, Vector3d> now = new HashMap<>();
	private Map<Long, Vector3d> before = new HashMap<>();
	private Map<Double, Layer> last = Map.of();

	private static final LodClouds CURRENT = new LodClouds();

	public static LodClouds current() {
		return CURRENT;
	}

	/** Shadows are drawn first, from an older position; what counts is the last one. */
	public void draw(long sheet, double x, double y, double z) {
		now.put(sheet, new Vector3d(x, y, z));
	}

	/** The layers drawn since the last call. */
	public List<Layer> take() {
		Map<Double, Layer> layers = new TreeMap<>();
		Map<Double, Double> closest = new HashMap<>();
		now.forEach((sheet, position) -> {
			Vector3d old = before.get(sheet);
			if (old == null || Math.abs(position.x - old.x) > MAX_STEP || Math.abs(position.z - old.z) > MAX_STEP) {
				layers.putIfAbsent(position.y, last.getOrDefault(position.y, new Layer(position.y, 0, 0)));
				return;
			}
			// Their positions are floats: the closer to zero, the less they are rounded.
			double size = Math.abs(position.x) + Math.abs(position.z);
			if (size < closest.getOrDefault(position.y, Double.MAX_VALUE)) {
				closest.put(position.y, size);
				layers.put(position.y, new Layer(position.y, position.x - old.x, position.z - old.z));
			}
		});
		Map<Long, Vector3d> reused = before;
		before = now;
		now = reused;
		now.clear();
		last = layers;
		return new ArrayList<>(layers.values()).subList(0, Math.min(MAX_LAYERS, layers.size()));
	}
}
