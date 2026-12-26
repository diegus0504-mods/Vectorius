/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.motion;

import org.lwjgl.system.MemoryUtil;

/** A growing list of xyz floats outside the Java heap, so hundreds of thousands can be copied per frame. */
final class Positions {
	static final int BYTES = 12;

	private long address;
	private int capacity;
	private int size;

	void clear() {
		size = 0;
	}

	void release() {
		MemoryUtil.nmemFree(address);
		address = 0;
		capacity = 0;
		size = 0;
	}

	int size() {
		return size;
	}

	/** Returns the index of the first of {@code vertices} new positions. Addresses taken before are no longer valid. */
	int allocate(int vertices) {
		int first = size;
		size += vertices;
		if (size > capacity) {
			capacity = Math.max(size, Math.max(4096, capacity * 2));
			address = MemoryUtil.nmemReallocChecked(address, (long) capacity * BYTES);
		}
		return first;
	}

	long address(int index) {
		return address + (long) index * BYTES;
	}
}
