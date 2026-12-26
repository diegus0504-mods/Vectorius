/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.textures.GpuTexture;

public final class Readback {
	private Readback() {
	}

	/** Copies mip 0 into {@code target} and runs {@code whenReady} once the GPU is done. */
	public static void copy(CommandEncoder encoder, GpuTexture source, GpuBuffer target, Runnable whenReady) {
		encoder.copyTextureToBuffer(source, target, 0, 0);
		RenderSystem.queueFencedTask(whenReady);
	}
}
