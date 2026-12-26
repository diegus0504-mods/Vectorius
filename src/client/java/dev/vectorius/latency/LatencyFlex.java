/*
 * Copyright 2021 Tatsuyuki Ishi
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * Changed for Vectorius: rewritten in Java from latencyflex.h.
 */
package dev.vectorius.latency;

import java.util.Arrays;

/**
 * LatencyFleX, of Tatsuyuki Ishi. Even frames go a little faster than the card can and tell how fast that is, odd ones
 * a little slower and tell how long a frame takes when none waits in front of it.
 */
final class LatencyFlex implements FramePacer {
	private static final int FRAMES = 16;
	private static final double UP = 1.1;
	private static final double DOWN = 0.985;
	/** The original takes 1 ms, and without shaders the frames of this game may be shorter. */
	private static final long SHORTEST = 100_000;
	private static final long LONGEST = 50_000_000;

	private final long[] beginTimes = new long[FRAMES];
	private final long[] beginFrames = new long[FRAMES];
	private final long[] projectedEnds = new long[FRAMES];
	private final long[] corrections = new long[FRAMES];
	private final Average latency = new Average(0.3, false);
	private final Average frameTime = new Average(0.3, false);
	private final Average correction = new Average(0.5, true);
	private long lastBegun = -1;
	private long lastEnded = -1;
	private long lastEnd;
	private boolean projecting;
	private long projectionBase;
	private long lastError;

	LatencyFlex() {
		Arrays.fill(beginFrames, -1);
	}

	private static int slot(long frame) {
		return (int) (frame % FRAMES);
	}

	private static boolean isFast(long frame) {
		return frame % 2 == 0;
	}

	@Override
	public long target(long frame, long now) {
		if (lastEnded < 0) {
			return now;
		}
		long correct = 0;
		if (!projecting) {
			projecting = true;
			projectionBase = lastEnd;
		} else {
			// Only being late counts, without what the last correction already did about it: being early is what pacing is for.
			long error = lastEnd - (projectionBase + projectedEnds[slot(lastEnded)]);
			correction.update(Math.max(0, error) - Math.max(0, lastError - corrections[slot(lastEnded)]));
			lastError = error;
			correct = Math.round(correction.get());
		}
		corrections[slot(frame)] = correct;
		long before = projectedEnds[slot(lastBegun)];
		long frames = frame - lastBegun;
		long target = projectionBase + before + correct
			+ Math.round((frames + 1 / (isFast(frame) ? UP : 1) - 1) * frameTime.get() / DOWN - latency.get());
		projectedEnds[slot(frame)] = before + correct + Math.round(frames * frameTime.get() / DOWN);
		return target;
	}

	@Override
	public void begin(long frame, long target, long time) {
		beginFrames[slot(frame)] = frame;
		beginTimes[slot(frame)] = time;
		lastBegun = frame;
		if (projecting) {
			long forced = time - target;
			projectedEnds[slot(frame)] += forced;
			corrections[slot(frame)] += forced;
			lastError += forced;
		}
	}

	@Override
	public void end(long frame, long submitted, long done) {
		if (beginFrames[slot(frame)] != frame) {
			return;
		}
		beginFrames[slot(frame)] = -1;
		if (!isFast(frame)) {
			latency.update(done - beginTimes[slot(frame)]);
		} else if (lastEnded >= 0) {
			frameTime.update(Math.clamp((done - lastEnd) / (frame - lastEnded), SHORTEST, LONGEST));
		}
		lastEnded = frame;
		lastEnd = done;
	}
}
