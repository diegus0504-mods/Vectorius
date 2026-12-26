/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.mixin.upscale;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(RenderTarget.class)
public interface RenderTargetAccessor {
	@Accessor("colorFormat")
	GpuFormat vectorius$colorFormat();

	@Accessor("depthFormat")
	GpuFormat vectorius$depthFormat();

	@Accessor("colorTexture")
	void vectorius$setColor(GpuTexture texture);

	@Accessor("colorTextureView")
	void vectorius$setColorView(GpuTextureView view);

	@Accessor("depthTexture")
	void vectorius$setDepth(GpuTexture texture);

	@Accessor("depthTextureView")
	void vectorius$setDepthView(GpuTextureView view);
}
