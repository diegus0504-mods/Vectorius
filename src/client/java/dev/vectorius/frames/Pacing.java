/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.frames;

import java.util.Arrays;

/**
 * When to show each picture. Tracks the median-filtered interval between ready frames and paces generated and real
 * pictures symmetrically without a fixed speed bias, trimming smoothly only when frames actually wait in line.
 * Times are those of {@link System#nanoTime}.
 */
final class Pacing {
	/** A longer one is no pace but the game loading something. */
	private static final double LONGEST = 100e6;
	private static final double SMOOTH = 0.12;
	private static final int WINDOW = 9;
	/** Slight margin so random jitter does not accumulate delay without breaking cadence symmetry. */
	private static final double HURRY = 0.982;

	/** How much of the time a finished frame had to wait is taken off the next interval. */
	private static final double CATCH_UP = 0.25;
	/** Waiting up to this fraction of a frame (or 0.8 ms) is tolerated as jitter margin. */
	private static final double MAX_TOLERATED = 0.8e6;

	/** Small buffer so a slightly slower frame still arrives in time under VSync/display cap. */
	private static final double WAIT_WANTED = 0.7e6;
	private static final double HOLD_SMOOTH = 0.05;

	private final double[] recent = new double[WINDOW];
	private final double[] scratch = new double[WINDOW];
	private int count;
	private int next;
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
			count = 0;
			next = 0;
		} else if (interval == 0) {
			interval = since;
			pace = since;
			record(since);
		} else {
			// One that took long is no reason to hold back all that follow.
			double clamped = Math.min(since, interval * 2);
			record(clamped);
			double target = median();
			interval += (target - interval) * SMOOTH;
			pace += (since - pace) * SMOOTH;
			double tolerated = Math.min(MAX_TOLERATED, interval * 0.05);
			double behind = Math.max(0, now - ready - tolerated);
			if (behind > 0) {
				interval = Math.max(0, interval - behind * CATCH_UP);
			}
		}
		lastReady = ready;
		if (lastShown == 0) {
			return now;
		}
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

	long stepNanos() {
		return half();
	}

	private long half() {
		return Math.round(interval * HURRY / 2.0);
	}

	private void record(double sample) {
		recent[next] = sample;
		next = (next + 1) % WINDOW;
		if (count < WINDOW) {
			count++;
		}
	}

	private double median() {
		System.arraycopy(recent, 0, scratch, 0, count);
		Arrays.sort(scratch, 0, count);
		return scratch[count / 2];
	}
}
