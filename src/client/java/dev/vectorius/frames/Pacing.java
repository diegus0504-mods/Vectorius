/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.frames;

/**
 * When to show each picture. The one in between goes as soon as the card is done with both, and the frame of the game half
 * of the usual time between frames later. Times are those of {@link System#nanoTime}.
 */
final class Pacing {
	/** A longer one is no pace but the game loading something. */
	private static final double LONGEST = 100e6;
	private static final double SMOOTH = 0.1;
	/** A bit faster than the game, so that whatever a slow frame delays is made up for. */
	private static final double HURRY = 0.96;

	/** How much of the time a finished frame had to wait is taken off the next one. */
	private static final double CATCH_UP = 0.2;
	/** Waiting this long is no reason for anything: it is what the game is asked to leave. */
	private static final double TOLERATED = 1e6;

	/** Some, so that a frame a bit slower than the others is still there in time. */
	private static final double WAIT_WANTED = 0.7e6;
	private static final double HOLD_SMOOTH = 0.05;

	private double interval;
	/** The usual time between frames, whoever is to blame for it. */
	private double pace;
	private long lastReady;
	private long lastShown;

	/**
	 * The game does not get far ahead of the screen, so showing frames slowly makes it slow too, and the time between its
	 * frames alone would never tell. A frame that was ready before its turn does.
	 *
	 * @param ready when the card was done with a frame
	 * @return when to show the picture in between
	 */
	long middle(long ready, long now) {
		double since = ready - lastReady;
		if (lastReady == 0 || since > LONGEST) {
			interval = 0;
			pace = 0;
			lastShown = 0;
		} else if (interval == 0) {
			interval = since;
			pace = since;
		} else {
			// One that took long is no reason to hold back all that follow.
			interval += (Math.min(since, interval * 2) - interval) * SMOOTH;
			pace += (since - pace) * SMOOTH;
			interval = Math.max(0, interval - Math.max(0, now - ready - TOLERATED) * CATCH_UP);
		}
		lastReady = ready;
		return Math.max(now, lastShown + half());
	}

	/**
	 * How long the game should wait before it reads the mouse: when the screen is the slow one, frames that are ready
	 * early only get old.
	 *
	 * @param before what it waits now
	 */
	long hold(long before, long ready, long now) {
		return (long) Math.clamp(before + (now - ready - WAIT_WANTED) * HOLD_SMOOTH, 0, pace);
	}

	/** @return when to show the frame itself */
	long real(long middleShown) {
		return middleShown + half();
	}

	/** The frame was shown. */
	void shown(long now) {
		lastShown = now;
	}

	private long half() {
		return (long) (interval * HURRY / 2);
	}
}
