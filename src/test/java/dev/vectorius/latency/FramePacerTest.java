/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.latency;

import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.function.Supplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** With a pretended game: the processor prepares a frame, the card draws it when it is done with the others, two at most in line. */
class FramePacerTest {
	private static final double MS = 1e6;
	private static final int FRAMES = 2000;

	private record Frame(long id, long submitted, long done) {
	}

	private record Result(double latency, double frameTime) {
	}

	private static Result play(FramePacer pacer, double processorMs, double cardMs) {
		ArrayDeque<Frame> told = new ArrayDeque<>();
		long[] done = new long[FRAMES];
		long now = 1_000_000_000;
		double latency = 0;
		for (int i = 0; i < FRAMES; i++) {
			long begin = now;
			if (pacer != null) {
				while (!told.isEmpty() && told.getFirst().done <= now) {
					Frame frame = told.removeFirst();
					pacer.end(frame.id, frame.submitted, frame.done);
				}
				long target = pacer.target(i + 1, now);
				begin = Math.max(now, target);
				pacer.begin(i + 1, target, begin);
			}
			long submitted = begin + (long) (processorMs * MS);
			done[i] = Math.max(submitted, i == 0 ? 0 : done[i - 1]) + (long) (cardMs * MS);
			told.add(new Frame(i + 1, submitted, done[i]));
			now = Math.max(submitted, i < 2 ? 0 : done[i - 2]);
			if (i >= FRAMES / 2) {
				latency += (done[i] - begin) / MS;
			}
		}
		return new Result(latency / (FRAMES / 2), (done[FRAMES - 1] - done[FRAMES / 2 - 1]) / MS / (FRAMES / 2));
	}

	private static void shortens(Supplier<FramePacer> pacer, double most, double slower) {
		Result without = play(null, 2, 10);
		Result with = play(pacer.get(), 2, 10);
		assertEquals(30, without.latency, 0.5);
		assertTrue(with.latency < most, "latency " + with.latency);
		assertTrue(with.frameTime < without.frameTime * slower, "frame time " + with.frameTime);
	}

	private static final SyncPacer.Sync NO_SYNC = new SyncPacer.Sync() {
		@Override
		public boolean active() {
			return false;
		}

		@Override
		public long period() {
			return 0;
		}

		@Override
		public long vblank() {
			return 0;
		}
	};

	@Test
	void latencyFlexLeavesNoFrameWaiting() {
		shortens(LatencyFlex::new, 13.5, 1.02);
	}

	@Test
	void latencyFlex2LeavesOnlyItsSpareTime() {
		shortens(LatencyFlex2::new, 14.5, 1.001);
	}

	@Test
	void syncPacerEliminatesQueueWithMinimalSpareAndZeroLoss() {
		shortens(() -> new SyncPacer(NO_SYNC), 12.6, 1.005);
	}

	@Test
	void syncPacerAlignsToRefreshUnderVsync() {
		long period = Math.round(1e9 / 144.0);
		long origin = 1_000_000_000L;
		SyncPacer pacer = new SyncPacer(new SyncPacer.Sync() {
			@Override
			public boolean active() {
				return true;
			}

			@Override
			public long period() {
				return period;
			}

			@Override
			public long vblank() {
				return origin;
			}
		});
		ArrayDeque<Frame> told = new ArrayDeque<>();
		long[] done = new long[FRAMES];
		long[] disp = new long[FRAMES];
		long now = origin;
		double latency = 0;
		for (int i = 0; i < FRAMES; i++) {
			while (!told.isEmpty() && told.getFirst().done <= now) {
				Frame frame = told.removeFirst();
				pacer.end(frame.id, frame.submitted, frame.done);
			}
			long target = pacer.target(i + 1, now);
			long begin = Math.max(now, target);
			pacer.begin(i + 1, target, begin);
			long acqEnd = i >= 2 ? Math.max(begin, disp[i - 2]) : begin;
			pacer.acquired(acqEnd - begin);
			long submitted = acqEnd + (long) (1.2 * MS);
			done[i] = Math.max(submitted, i == 0 ? 0 : done[i - 1]) + (long) (5.0 * MS);
			long minDisp = Math.max(done[i], i == 0 ? done[i] : disp[i - 1] + period / 2);
			disp[i] = origin + Math.ceilDiv(minDisp - origin, period) * period;
			told.add(new Frame(i + 1, submitted, done[i]));
			now = Math.max(submitted, i < 2 ? 0 : done[i - 2]);
			if (i >= FRAMES / 2) {
				latency += (done[i] - begin) / MS;
			}
		}
		double avgLatency = latency / (FRAMES / 2);
		double avgFrame = (done[FRAMES - 1] - done[FRAMES / 2 - 1]) / MS / (FRAMES / 2);
		assertTrue(avgLatency < 6.5, "latency " + avgLatency);
		assertEquals(1000.0 / 144.0, avgFrame, 0.15);
	}

	/** Then nothing waits and there is nothing to win. The first one still tries every other frame a bit faster, which can not be, and loses 5 %. */
	@Test
	void doesNotSlowDownWhenTheProcessorIsTheSlowOne() {
		double without = play(null, 10, 3).frameTime;
		double first = play(new LatencyFlex(), 10, 3).frameTime;
		double second = play(new LatencyFlex2(), 10, 3).frameTime;
		double sync = play(new SyncPacer(NO_SYNC), 10, 3).frameTime;
		assertTrue(first < without * 1.06, "frame time " + first + " instead of " + without);
		assertTrue(second < without * 1.001, "frame time " + second + " instead of " + without);
		assertTrue(sync < without * 1.001, "frame time " + sync + " instead of " + without);
	}

	@Test
	void goesOnAfterFramesThatWereNeverDrawn() {
		for (FramePacer pacer : new FramePacer[] {new LatencyFlex(), new LatencyFlex2(), new SyncPacer(NO_SYNC)}) {
			long now = 1_000_000_000;
			for (int i = 1; i < 200; i++) {
				long target = pacer.target(i, now);
				long begin = Math.max(now, target);
				assertTrue(begin - now < 100_000_000, "waits " + (begin - now) / MS);
				pacer.begin(i, target, begin);
				now = begin + 5_000_000;
				if (i < 50 || i > 100) {
					pacer.end(i, begin + 1_000_000, now);
				}
			}
		}
	}
}
