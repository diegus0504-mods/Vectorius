/*
 * Copyright Tatsuyuki Ishi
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
 * Changed for Vectorius: rewritten in Java from the core of LatencyFleX 2, with the two sections of a frame of this
 * game, the processor and the card, instead of any number of them.
 */
package dev.vectorius.latency;

import java.util.ArrayDeque;

/**
 * LatencyFleX 2, of Tatsuyuki Ishi. The frames begin as far apart as the slower of the processor and the card needs, and
 * a bit more or less until the work waits just {@link #SPARE} in front of the card.
 */
final class LatencyFlex2 implements FramePacer {
	private static final double ALPHA = 0.15;
	private static final double BETA = 0.3;
	/** With nothing at all waiting, the card would have nothing to do whenever a frame is a little late. */
	private static final long SPARE = 2_000_000;
	private static final long MAX_ERROR = 25_000_000;
	private static final long MAX_FRAME_TIME = 50_000_000;

	private static final class Frame {
		final long id;
		final long predictedBegin;
		/** How much less will be waiting because of this frame. */
		final long correction;
		long begin;

		Frame(long id, long predictedBegin, long correction) {
			this.id = id;
			this.predictedBegin = predictedBegin;
			this.correction = correction;
		}
	}

	private final ArrayDeque<Frame> running = new ArrayDeque<>();
	private final Average processor = new Average(BETA, false);
	private final Average card = new Average(BETA, false);
	private long lastPredicted;
	private boolean started;
	private boolean measured;
	private long waiting;
	private long lastDone;

	@Override
	public long target(long frame, long now) {
		long error = 0;
		if (measured) {
			error = waiting;
			for (Frame other : running) {
				error = Math.max(0, error + other.correction);
			}
			error = Math.clamp(error - SPARE, -MAX_ERROR, MAX_ERROR);
		}
		long correction = (long) -(ALPHA * error);
		long target = now;
		if (started) {
			target = lastPredicted + (long) Math.max(processor.get(), card.get()) - correction;
			if (target <= now) {
				correction -= now - target;
				target = now;
			}
		}
		started = true;
		lastPredicted = target;
		running.add(new Frame(frame, target, correction));
		return target;
	}

	@Override
	public void begin(long frame, long target, long time) {
		running.getLast().begin = time;
	}

	@Override
	public void end(long frame, long submitted, long done) {
		// One that was never given to the card has nothing to tell.
		while (!running.isEmpty() && running.getFirst().id < frame) {
			running.removeFirst();
		}
		if (running.isEmpty() || running.getFirst().id != frame) {
			return;
		}
		Frame ended = running.removeFirst();
		processor.update(Math.clamp(submitted - ended.begin, 0, MAX_FRAME_TIME));
		if (lastDone != 0) {
			waiting = Math.max(0, lastDone - submitted);
			card.update(Math.clamp(done - Math.max(lastDone, submitted), 0, MAX_FRAME_TIME));
			measured = true;
		}
		lastDone = done;
	}
}
