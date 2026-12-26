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
import dev.vectorius.render.Target;
import net.minecraft.client.renderer.MappableRingBuffer;

/** The sharpening of FSR, the same for every upscaler. */
final class Sharpening implements AutoCloseable {
	private static final String UNIFORMS = "VectoriusSharpen";
	/** Of the scale of AMD, where each step halves the effect. */
	private static final float WEAKEST = 2;

	private final FullscreenPass pass = new FullscreenPass("sharpen", GpuFormat.RGBA8_UNORM, false, BindGroupLayout.builder()
		.withUniform(UNIFORMS, UniformType.UNIFORM_BUFFER).withUniform("ColorSampler", UniformType.COMBINED_IMAGE_SAMPLER).build());
	private final MappableRingBuffer uniforms = new MappableRingBuffer(() -> "Vectorius sharpen", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE,
		new Std140SizeCalculator().putVec4().get());
	private final Target soft = new Target("Vectorius not sharpened");

	/** Where to put what {@link #sharpen} will take. */
	GpuTextureView input(int width, int height) {
		soft.ensure(GpuFormat.RGBA8_UNORM, width, height);
		return soft.view();
	}

	/**
	 * @param amount above 0 and up to 1
	 * @param sharp the picture already is, and only wants much of this if asked for much
	 */
	void sharpen(GpuTextureView output, float amount, boolean sharp) {
		uniforms.rotate();
		GpuBuffer buffer = uniforms.currentBuffer();
		try (GpuBufferSlice.MappedView view = buffer.map(false, true)) {
			Std140Builder.intoBuffer(view.data()).putVec4((float) Math.pow(2, -WEAKEST * (1 - amount)) * (sharp ? amount * amount : 1), 0, 0, 0);
		}
		try (RenderPass drawing = pass.begin(output)) {
			drawing.setUniform(UNIFORMS, buffer);
			drawing.setUniform("ColorSampler", soft.view(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
			drawing.draw(3, 1, 0, 0);
		}
	}

	@Override
	public void close() {
		soft.close();
		uniforms.close();
	}
}
