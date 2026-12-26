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
import dev.vectorius.compat.FullscreenPass;
import net.minecraft.client.renderer.MappableRingBuffer;

/** Only looks at the picture it is given, so it needs neither vectors nor moved frames. Works on any card and with both graphics APIs. */
final class Fsr1Upscaler implements Scaler {
	private static final String UNIFORMS = "VectoriusUpscale";

	private final FullscreenPass pass = new FullscreenPass("fsr1_upscale", GpuFormat.RGBA8_UNORM, false, BindGroupLayout.builder()
		.withUniform(UNIFORMS, UniformType.UNIFORM_BUFFER).withUniform("ColorSampler", UniformType.COMBINED_IMAGE_SAMPLER).build());
	private final MappableRingBuffer uniforms = new MappableRingBuffer(() -> "Vectorius FSR 1", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE,
		new Std140SizeCalculator().putVec4().get());

	@Override
	public String name() {
		return "FSR 1";
	}

	@Override
	public void upscale(Frame frame) {
		uniforms.rotate();
		GpuBuffer buffer = uniforms.currentBuffer();
		try (GpuBufferSlice.MappedView view = buffer.map(false, true)) {
			Std140Builder.intoBuffer(view.data()).putVec4(frame.small().width, frame.small().height, frame.width(), frame.height());
		}
		try (RenderPass drawing = pass.begin(frame.output())) {
			drawing.setUniform(UNIFORMS, buffer);
			drawing.setUniform("ColorSampler", frame.color(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
			drawing.draw(3, 1, 0, 0);
		}
	}

	@Override
	public void close() {
		uniforms.close();
	}
}
