/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.api;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.vectorius.Vectorius;
import org.jspecify.annotations.Nullable;

/** What a temporal upscaler reads. Only meaningful on the render thread, after the level is drawn. */
public final class VectoriusApi {
	private VectoriusApi() {
	}

	/** RG16F at render resolution holding {@code previousUv - currentUv}, or null before the first frame. */
	public static @Nullable GpuTextureView velocity() {
		return Vectorius.renderer().velocityView();
	}

	/**
	 * R8 at render resolution: how little of the last frame to keep in each pixel, 0 to 1. Rain, snow, and what
	 * shows through glass, water and changing particles. Null before the first frame.
	 */
	public static @Nullable GpuTextureView reactive() {
		return Vectorius.renderer().reactiveView();
	}

	/** False after a teleport, resize or world change: accumulated history must be dropped. */
	public static boolean isHistoryValid() {
		return Vectorius.renderer().isHistoryValid();
	}
}
