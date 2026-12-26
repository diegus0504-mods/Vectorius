/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.motion;

import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;

import java.nio.ByteBuffer;

public interface DrawAccess {
	int vectorius$vertexCount();

	int vectorius$byteSize();

	PrimitiveTopology vectorius$topology();

	ByteBuffer vectorius$slice(int index);
}
