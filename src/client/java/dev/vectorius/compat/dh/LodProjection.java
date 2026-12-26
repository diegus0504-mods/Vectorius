/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.dh;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/**
 * What the shader pack was told to draw Distant Horizons with. Asking again later gives another answer:
 * its near plane follows how fast the camera has been moving.
 */
public final class LodProjection {
	private static final Matrix4f LAST = new Matrix4f();

	private LodProjection() {
	}

	public static Matrix4fc remember(Matrix4fc projection) {
		LAST.set(projection);
		return projection;
	}

	static Matrix4fc last() {
		return LAST;
	}
}
