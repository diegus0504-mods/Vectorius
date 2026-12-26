/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.frames;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PacingTest {
	private static final long MS = 1_000_000;

	/** What the screen sees of a game that is never more than three frames ahead. */
	private static final class Game {
		final Pacing pacing = new Pacing();
		final long[] done = new long[3];
		long ready = 1;
		long free = 1;
		int frame;
		long middle;
		long real;
		long readyNow;

		void frame(double takes, double presenting) {
			// The card draws one after the other, and the game starts none until there is room.
			ready = Math.max(ready, done[frame % 3]) + (long) (takes * MS);
			readyNow = ready;
			long now = Math.max(ready, free);
			middle = Math.max(now, pacing.middle(ready, now));
			real = Math.max(middle, pacing.real(middle));
			pacing.shown(real);
			free = real + (long) (presenting * MS);
			done[frame++ % 3] = free;
		}
	}

	@Test
	void doesNotHoldTheGameBack() {
		Game game = new Game();
		// It gets faster: the pace of before must not stay.
		for (int i = 0; i < 100; i++) {
			game.frame(12, 0.4);
		}
		for (int i = 0; i < 200; i++) {
			game.frame(5, 0.4);
		}
		long before = game.ready;
		for (int i = 0; i < 100; i++) {
			game.frame(5, 0.4);
		}
		assertEquals(5, (game.ready - before) / 100.0 / MS, 0.1);
	}

	@Test
	void showsThemEvenly() {
		Game game = new Game();
		Random random = new Random(1);
		for (int i = 0; i < 200; i++) {
			game.frame(8 + random.nextDouble(), 0.2);
		}
		long last = game.real;
		for (int i = 0; i < 100; i++) {
			game.frame(8 + random.nextDouble(), 0.2);
			assertEquals(4.25, (game.middle - last) / (double) MS, 1.2);
			assertEquals(4.25, (game.real - game.middle) / (double) MS, 0.6);
			// Half a frame is what it has to wait, not more.
			assertTrue(game.real - game.readyNow < 5.5 * MS);
			last = game.real;
		}
	}

	/** The game would do a frame in 3 ms, and the screen takes a picture every 7. */
	@Test
	void framesDoNotGetOldWaitingForTheScreen() {
		Pacing pacing = new Pacing();
		long[] done = new long[3];
		long free = 1;
		long before = 1;
		long hold = 0;
		long waited = 0;
		for (int i = 0; i < 600; i++) {
			long ready = Math.max(before, done[i % 3]) + hold + 3 * MS;
			before = ready;
			long now = Math.max(ready, free);
			pacing.middle(ready, now);
			hold = pacing.hold(hold, ready, now);
			// Nothing leaves before the next two refreshes.
			free = (now / (7 * MS) + 2) * 7 * MS;
			pacing.shown(free);
			done[i % 3] = free;
			waited = now - ready;
			if (i > 500) {
				assertTrue(waited < 2 * MS, "waited " + waited / 1e6);
				assertTrue(ready - done[(i + 2) % 3] < 7 * MS);
			}
		}
	}

	@Test
	void forgetsAPause() {
		Game game = new Game();
		for (int i = 0; i < 50; i++) {
			game.frame(8, 0.2);
		}
		game.frame(2000, 0.2);
		assertEquals(game.readyNow, game.middle);
		assertEquals(game.middle, game.real);
	}
}
