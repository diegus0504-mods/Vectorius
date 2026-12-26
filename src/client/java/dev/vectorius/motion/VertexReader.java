/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.motion;

import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;

import java.nio.ByteBuffer;

/** Reads positions out of a draw, whose vertices are spread over several slices of memory. */
final class VertexReader {
	private @Nullable DrawAccess draw;
	private int stride;
	private int slice;
	private int sliceFirst;
	private int sliceVertices;
	private long sliceAddress;

	/** Neighbouring segments share their draw, and come in order. */
	void open(DrawAccess draw) {
		if (this.draw != draw) {
			this.draw = draw;
			// Every format puts the position first, extended ones included.
			stride = draw.vectorius$byteSize() / draw.vectorius$vertexCount();
			rewind();
		}
	}

	void close() {
		draw = null;
	}

	private void rewind() {
		sliceFirst = 0;
		load(0);
	}

	private void load(int index) {
		ByteBuffer data = draw.vectorius$slice(index);
		slice = index;
		sliceAddress = MemoryUtil.memAddress(data);
		sliceVertices = data.remaining() / stride;
	}

	void copy(int first, int count, long target) {
		if (first < sliceFirst) {
			rewind();
		}
		while (count > 0) {
			while (first >= sliceFirst + sliceVertices) {
				sliceFirst += sliceVertices;
				load(slice + 1);
			}
			int here = Math.min(count, sliceFirst + sliceVertices - first);
			long from = sliceAddress + (long) (first - sliceFirst) * stride;
			for (int i = 0; i < here; i++) {
				MotionTracker.copyPosition(from, target);
				from += stride;
				target += Positions.BYTES;
			}
			first += here;
			count -= here;
		}
	}
}
