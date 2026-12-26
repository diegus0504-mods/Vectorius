/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.upscale;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.textures.GpuTextureView;

/** Turns small pictures into one of the size of the screen, usually with the help of their vectors. */
interface Scaler extends AutoCloseable {
	/**
	 * @param small what was just drawn, moved by {@code jitter}
	 * @param color of {@code small}
	 * @param output of the size of the screen
	 * @param reset nothing seen before is of any use
	 * @param verticalFov in radians
	 */
	record Frame(RenderTarget small, GpuTextureView color, GpuTextureView output, GpuTextureView depth, GpuTextureView velocity, GpuTextureView reactive, Jitter jitter, boolean reset,
		float milliseconds, float verticalFov, float near, float far) {
		int width() {
			return output.texture().getWidth(0);
		}

		int height() {
			return output.texture().getHeight(0);
		}
	}

	String name();

	void upscale(Frame frame);

	@Override
	void close();
}
