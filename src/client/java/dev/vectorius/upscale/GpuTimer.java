/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.upscale;

import com.mojang.blaze3d.systems.TimerQuery;
import org.jspecify.annotations.Nullable;

/** What the card takes for a part of the frame, only while somebody wants to know. */
public final class GpuTimer {
	private static final double SMOOTH = 0.05;
	private static final long FORGOTTEN = 1_000_000_000L;

	private boolean on;
	private boolean running;
	private @Nullable TimerQuery query;
	private double milliseconds;
	private long begun;

	public void setOn(boolean on) {
		this.on = on;
		if (!on) {
			milliseconds = 0;
		}
	}

	/** The usual of the last frames, or 0 if it is not known yet or no longer happens. */
	public double milliseconds() {
		return System.nanoTime() - begun < FORGOTTEN ? milliseconds : 0;
	}

	/** The answer of the card takes some frames, and until then the next question waits. */
	public void begin() {
		begun = System.nanoTime();
		if (on && query == null) {
			query = new TimerQuery();
		}
		running = on && query.getStatus() == TimerQuery.Status.NOT_RECORDING;
		if (running) {
			double last = query.get() / 1e6;
			if (last > 0) {
				milliseconds = milliseconds == 0 ? last : milliseconds + (last - milliseconds) * SMOOTH;
			}
			query.beginProfile();
		}
	}

	/** Can be used again. */
	public void close() {
		running = false;
		if (query != null) {
			query.close();
			query = null;
		}
	}

	public void end() {
		if (running) {
			query.endProfile();
			running = false;
		}
	}
}
