/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PanelTest {
	@Test
	void countsFrames() {
		Panel.FrameTimes times = new Panel.FrameTimes();
		long now = 1;
		times.add(now);
		for (int i = 0; i < 400; i++) {
			now += i % 100 == 0 ? 50_000_000 : 10_000_000;
			times.add(now);
		}
		assertEquals(50, times.slowest(), 1e-9);
		// The last second: 95 or so of 10 ms and one of 50.
		assertEquals(10.4, times.average(), 0.05);
	}
}
