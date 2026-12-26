/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.upscale;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RetryTest {
	private static final long SECOND = 1_000_000_000L;

	@Test
	void waitsLongerEachTimeAndGivesUp() {
		Retry retry = new Retry();
		assertFalse(retry.isDue(100 * SECOND));
		retry.failed(100 * SECOND);
		assertFalse(retry.isDue(102 * SECOND));
		assertTrue(retry.isDue(103 * SECOND));
		assertFalse(retry.isDue(200 * SECOND), "it says so only once");
		retry.failed(200 * SECOND);
		assertFalse(retry.isDue(205 * SECOND));
		assertTrue(retry.isDue(206 * SECOND));
		retry.failed(300 * SECOND);
		assertFalse(retry.isDue(1000 * SECOND));
	}

	@Test
	void startsOverWhenSomethingChanges() {
		Retry retry = new Retry();
		for (int i = 0; i < 3; i++) {
			retry.failed(0);
		}
		retry.reset();
		assertFalse(retry.isDue(1000 * SECOND));
		retry.failed(1000 * SECOND);
		assertTrue(retry.isDue(1003 * SECOND));
	}
}
