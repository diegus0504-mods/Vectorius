/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.motion;

import org.jspecify.annotations.Nullable;

/** Where the vertices of one piece of one object are, in this frame and in the one it was last seen before. */
public final class Track {
	/** Next piece of the same particle; almost none has a second one. */
	@Nullable Track next;

	int frame = -1;
	int offset;
	int vertices;

	private float pictureU;
	private float pictureV;
	/** Shows another part of the texture than a frame ago, so what was transparent may no longer be. */
	boolean pictureChanged;

	int previousFrame = -1;
	int previousOffset;
	int previousVertices;

	public void setPicture(float u, float v) {
		pictureChanged = u != pictureU || v != pictureV;
		pictureU = u;
		pictureV = v;
	}

	/** Returns false if it had already been placed in this frame. */
	boolean place(int frame, int offset, int vertices) {
		boolean first = this.frame != frame;
		if (first) {
			previousFrame = this.frame;
			previousOffset = this.offset;
			previousVertices = this.vertices;
			this.frame = frame;
		}
		this.offset = offset;
		this.vertices = vertices;
		return first;
	}

	/** Without the same vertices a frame ago there is nothing to compare with. */
	boolean hasPast() {
		return previousFrame == frame - 1 && previousVertices == vertices;
	}
}
