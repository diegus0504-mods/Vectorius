/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.latency;

import java.util.ArrayDeque;
import java.util.Arrays;

/**
 * Display-aligned and adaptive low-latency pacer.
 * With VSync and headroom to meet the refresh rate, aligns input sampling to finish just before each VBlank
 * (draining the swapchain FIFO queue to zero). Without VSync or when GPU-bound below refresh rate, paces
 * frames with a smooth, jitter-adaptive spare margin without sawtooth oscillation.
 */
final class SyncPacer implements FramePacer {
	interface Sync {
		boolean active();

		/** Refresh period in nanoseconds, or 0 if unknown. */
		long period();

		/** Any known VBlank timestamp in {@link System#nanoTime} coordinates, or 0 if unknown. */
		long vblank();
	}

	private static final double ALPHA = 0.15;
	private static final double BETA = 0.25;
	private static final double DEV_BETA = 0.15;
	private static final double BUDGET_SMOOTH = 0.05;
	private static final long MAX_ERROR = 25_000_000L;
	private static final long MAX_FRAME_TIME = 50_000_000L;
	private static final int WORK_WINDOW = 64;
	private static final int DRAIN_COOLDOWN = 60;
	private static final int DRAIN_STREAK = 4;
	private static final long MIN_SPARE = 250_000L;
	private static final long MAX_SPARE_FLOOR = 500_000L;
	private static final long INITIAL_SPARE = 600_000L;
	private static final long INITIAL_MARGIN = 450_000L;
	private static final long MIN_MARGIN = 150_000L;
	private static final long MAX_MARGIN = 1_500_000L;

	private static final class Frame {
		final long id;
		final long correction;
		final long targetVBlank;
		long begin;
		long acquireWait;

		Frame(long id, long correction, long targetVBlank) {
			this.id = id;
			this.correction = correction;
			this.targetVBlank = targetVBlank;
		}
	}

	private final Sync sync;
	private final ArrayDeque<Frame> running = new ArrayDeque<>();
	private final Average processor = new Average(BETA, false);
	private final Average card = new Average(BETA, false);
	private final Average processorDev = new Average(DEV_BETA, true);
	private final Average cardDev = new Average(DEV_BETA, true);
	private final long[] workWindow = new long[WORK_WINDOW];
	private final long[] scratch = new long[WORK_WINDOW];
	private int workCount;
	private int workNext;

	private long lastPredicted;
	private boolean started;
	private boolean measured;
	private long waiting;
	private long lastDone;
	private long lastVBlankTarget;
	private long spare = INITIAL_SPARE;
	private long margin = INITIAL_MARGIN;
	private long smoothedBudget;
	private int blockedStreak;
	private int drainCooldown;
	private boolean vsyncAlignedBefore;

	SyncPacer(Sync sync) {
		this.sync = sync;
	}

	@Override
	public long target(long frame, long now) {
		if (measured && sync.active()) {
			long period = sync.period();
			long vblank = sync.vblank();
			if (period > 0 && vblank > 0 && Math.max(processor.get(), card.get()) < period * 0.97) {
				long workEst = Math.round(processor.get() + card.get());
				long rawBudget = Math.min(period - 100_000L, Math.max(workEst, highWork()) + margin);
				smoothedBudget = smoothedBudget == 0 ? rawBudget
					: smoothedBudget + Math.round((rawBudget - smoothedBudget) * BUDGET_SMOOTH);
				long budget = smoothedBudget;
				long drain = 0;
				if (!vsyncAlignedBefore) {
					drain = period;
					drainCooldown = DRAIN_COOLDOWN;
					blockedStreak = 0;
					workCount = 0;
					workNext = 0;
				} else if (drainCooldown > 0) {
					drainCooldown--;
				} else if (blockedStreak >= DRAIN_STREAK) {
					drain = period;
					drainCooldown = DRAIN_COOLDOWN;
					blockedStreak = 0;
				}
				// Advance strictly one refresh at a time unless now itself has already passed the next VBlank.
				long minVb = !vsyncAlignedBefore ? now + budget + period : Math.max(lastVBlankTarget + period / 2, now) + drain;
				vsyncAlignedBefore = true;
				long k = Math.ceilDiv(minVb - vblank, period);
				long vb = vblank + k * period;
				long target = Math.max(now, vb - budget);
				lastVBlankTarget = vb;
				lastPredicted = target;
				started = true;
				running.add(new Frame(frame, 0, vb));
				return target;
			}
		}
		vsyncAlignedBefore = false;
		smoothedBudget = 0;
		blockedStreak = 0;

		// CPU-bound without VSync: nothing queues in front of the card, so never hold the CPU back.
		if (measured && processor.get() > card.get() * 1.03) {
			started = true;
			lastPredicted = now;
			running.add(new Frame(frame, 0, 0));
			return now;
		}

		long error = 0;
		if (measured) {
			error = waiting;
			for (Frame other : running) {
				error = Math.max(0, error + other.correction);
			}
			error = Math.clamp(error - spare, -MAX_ERROR, MAX_ERROR);
		}
		long correction = Math.round(-ALPHA * error);
		long target = now;
		if (started) {
			target = lastPredicted + Math.round(Math.max(processor.get(), card.get())) - correction;
			if (target <= now) {
				correction -= now - target;
				target = now;
			}
		}
		started = true;
		lastPredicted = target;
		running.add(new Frame(frame, correction, 0));
		return target;
	}

	@Override
	public void begin(long frame, long target, long time) {
		if (!running.isEmpty()) {
			running.getLast().begin = time;
		}
	}

	@Override
	public void acquired(long waitNanos) {
		if (!running.isEmpty()) {
			running.getLast().acquireWait += waitNanos;
		}
	}

	@Override
	public void end(long frame, long submitted, long done) {
		while (!running.isEmpty() && running.getFirst().id < frame) {
			running.removeFirst();
		}
		if (running.isEmpty() || running.getFirst().id != frame) {
			return;
		}
		Frame ended = running.removeFirst();
		long cpu = Math.clamp(submitted - ended.begin - ended.acquireWait, 0, MAX_FRAME_TIME);
		long period = sync.period();
		if (period > 0 && ended.acquireWait > period / 2) {
			blockedStreak++;
		} else {
			blockedStreak = 0;
		}
		if (processor.get() > 0) {
			processorDev.update(Math.abs(cpu - processor.get()));
		}
		processor.update(cpu);

		if (lastDone != 0) {
			long gap = lastDone - submitted;
			waiting = Math.max(0, gap);
			long gpu = Math.clamp(done - Math.max(lastDone, submitted), 0, MAX_FRAME_TIME);
			if (card.get() > 0) {
				cardDev.update(Math.abs(gpu - card.get()));
			}
			card.update(gpu);
			recordWork(cpu + gpu);
			measured = true;

			if (ended.targetVBlank == 0 && card.get() > processor.get() * 1.03) {
				if (gap < 0) {
					long ceiling = Math.max((long) (card.get() * 0.25), 500_000L);
					spare = Math.min(ceiling, spare + Math.min(100_000L, -gap / 3 + 25_000L));
				} else {
					long floor = Math.clamp(Math.round(1.5 * processorDev.get()), MIN_SPARE, MAX_SPARE_FLOOR);
					spare = Math.max(floor, spare - 3_000L);
				}
			}
			if (ended.targetVBlank > 0) {
				if (done > ended.targetVBlank) {
					margin = Math.min(MAX_MARGIN, margin + 80_000L);
				} else if (waiting > 150_000L) {
					margin = Math.max(MIN_MARGIN, margin - Math.min(60_000L, waiting / 4));
				} else if (ended.targetVBlank - done > margin + 250_000L) {
					margin = Math.max(MIN_MARGIN, margin - 3_000L);
				}
			}
		}
		lastDone = done;
	}

	private void recordWork(long work) {
		workWindow[workNext] = work;
		workNext = (workNext + 1) % WORK_WINDOW;
		if (workCount < WORK_WINDOW) {
			workCount++;
		}
	}

	private long highWork() {
		if (workCount < 8) {
			return Math.round(processor.get() + card.get() + processorDev.get() + cardDev.get());
		}
		System.arraycopy(workWindow, 0, scratch, 0, workCount);
		Arrays.sort(scratch, 0, workCount);
		return scratch[(int) (0.85 * (workCount - 1))];
	}
}
