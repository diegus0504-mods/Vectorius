/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.dh;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LodCloudsTest {
	private final LodClouds clouds = new LodClouds();

	private List<LodClouds.Layer> frame(double x) {
		clouds.draw(1, x + 1, 420, 0);
		clouds.draw(1, x, 420, 0);
		clouds.draw(2, x + 32768, 420, 0);
		clouds.draw(3, 2 * x, 932, 5);
		return clouds.take();
	}

	@Test
	void eachLayerSlidesOnItsOwn() {
		frame(10);
		assertEquals(List.of(new LodClouds.Layer(420, -0.5, 0), new LodClouds.Layer(932, -1, 0)), frame(9.5));
	}

	/** The sheets jump by the length of their pattern, and look the same as if they had not. */
	@Test
	void aJumpIsNotMovement() {
		frame(10);
		frame(9.5);
		assertEquals(-0.5, frame(32768 + 9).getFirst().x());
	}

	@Test
	void newCloudsStandStill() {
		assertEquals(0, frame(10).getFirst().x());
	}
}
