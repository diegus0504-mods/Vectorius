/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.upscale;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.buffers.Std140SizeCalculator;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.vectorius.compat.FullscreenPass;
import net.minecraft.client.renderer.MappableRingBuffer;

/** Puts what the upscaler was given over the right half of what it made. */
final class Comparison implements AutoCloseable {
	private static final String UNIFORMS = "VectoriusComparison";

	private final FullscreenPass pass = new FullscreenPass("comparison", GpuFormat.RGBA8_UNORM, true, BindGroupLayout.builder()
		.withUniform(UNIFORMS, UniformType.UNIFORM_BUFFER).withUniform("ColorSampler", UniformType.COMBINED_IMAGE_SAMPLER).build());
	private final MappableRingBuffer uniforms = new MappableRingBuffer(() -> "Vectorius comparison", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE,
		new Std140SizeCalculator().putVec4().get());

	void draw(RenderTarget small, Jitter jitter, GpuTextureView screen) {
		uniforms.rotate();
		GpuBuffer buffer = uniforms.currentBuffer();
		try (GpuBufferSlice.MappedView view = buffer.map(false, true)) {
			Std140Builder.intoBuffer(view.data()).putVec4(jitter == Jitter.NONE ? 0 : jitter.u(), jitter == Jitter.NONE ? 0 : jitter.v(), 1F / screen.texture().getWidth(0), 0);
		}
		try (RenderPass drawing = pass.begin(screen)) {
			drawing.setUniform(UNIFORMS, buffer);
			drawing.setUniform("ColorSampler", small.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
			drawing.draw(3, 1, 0, 0);
		}
	}

	@Override
	public void close() {
		uniforms.close();
	}
}
