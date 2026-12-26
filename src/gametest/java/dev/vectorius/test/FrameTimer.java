/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.test;

import com.mojang.blaze3d.systems.TimerQuery;
import com.sun.management.ThreadMXBean;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** What a frame costs, collected on the render thread while a bucket is set. */
public final class FrameTimer {
	public static final class Bucket {
		public final List<Double> renderMs = new ArrayList<>();
		public final List<Double> frameMs = new ArrayList<>();
		public final List<Double> passCpuMs = new ArrayList<>();
		public final List<Double> passGpuMs = new ArrayList<>();
		public final List<Double> allocatedKb = new ArrayList<>();
	}

	private static final int SETTLE_FRAMES = 8;
	private static final ThreadMXBean THREADS = (ThreadMXBean) ManagementFactory.getThreadMXBean();

	private static Bucket bucket;
	private static int skip;
	private static long start;
	private static long passStart;
	private static long allocated;
	private static TimerQuery query;
	private static boolean queryRunning;

	private FrameTimer() {
	}

	public static void record(Bucket into) {
		bucket = into;
		skip = SETTLE_FRAMES;
	}

	public static void beginRender() {
		long now = System.nanoTime();
		if (bucket != null && skip == 0) {
			bucket.frameMs.add((now - start) / 1e6);
		}
		start = now;
		allocated = THREADS.getCurrentThreadAllocatedBytes();
	}

	public static void endRender() {
		if (bucket == null) {
			return;
		}
		if (skip > 0) {
			skip--;
			return;
		}
		bucket.renderMs.add((System.nanoTime() - start) / 1e6);
		bucket.allocatedKb.add((THREADS.getCurrentThreadAllocatedBytes() - allocated) / 1024.0);
	}

	public static void beginPasses() {
		if (query == null) {
			query = new TimerQuery();
		}
		queryRunning = bucket != null && query.getStatus() == TimerQuery.Status.NOT_RECORDING;
		if (queryRunning) {
			if (skip == 0 && query.get() > 0) {
				bucket.passGpuMs.add(query.get() / 1e6);
			}
			query.beginProfile();
		}
		passStart = System.nanoTime();
	}

	public static void endPasses() {
		if (bucket != null && skip == 0) {
			bucket.passCpuMs.add((System.nanoTime() - passStart) / 1e6);
		}
		if (queryRunning) {
			query.endProfile();
		}
	}

	public static double percentile(List<Double> values, double p) {
		if (values.isEmpty()) {
			return 0;
		}
		List<Double> sorted = new ArrayList<>(values);
		Collections.sort(sorted);
		return sorted.get((int) Math.min(sorted.size() - 1, sorted.size() * p));
	}
}
