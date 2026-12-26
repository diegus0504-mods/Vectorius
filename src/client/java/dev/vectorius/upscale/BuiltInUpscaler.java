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
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import dev.vectorius.compat.FullscreenPass;
import dev.vectorius.render.Target;
import net.minecraft.client.renderer.MappableRingBuffer;

/** Works on any card and with both graphics APIs. */
final class BuiltInUpscaler implements Scaler {
	private static final String UNIFORMS = "VectoriusUpscale";

	private final FullscreenPass expectedPass = new FullscreenPass("temporal_expected", GpuFormat.RGBA16_FLOAT, false,
		layout("ColorSampler", "DepthSampler", "PreviousDepthSampler", "VelocitySampler", "HistorySampler"));
	private final FullscreenPass upscalePass = new FullscreenPass("temporal_upscale", GpuFormat.RGBA16_FLOAT, false,
		layout("ColorSampler", "DepthSampler", "VelocitySampler", "ReactiveSampler", "ExpectedSampler", "HistorySampler"));
	private final FullscreenPass presentPass = new FullscreenPass("temporal_present", GpuFormat.RGBA8_UNORM, false,
		BindGroupLayout.builder().withUniform("ColorSampler", UniformType.COMBINED_IMAGE_SAMPLER).build());
	private final MappableRingBuffer uniforms = new MappableRingBuffer(() -> "Vectorius upscale", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE,
		new Std140SizeCalculator().putVec4().putVec4().putVec4().get());
	private Target history = new Target("Vectorius upscaled");
	private Target previous = new Target("Vectorius previous upscaled");
	private final Target expected = new Target("Vectorius unexpected");
	private final Target previousDepth = new Target("Vectorius previous depth");
	private Jitter previousJitter = Jitter.NONE;

	private static BindGroupLayout layout(String... samplers) {
		BindGroupLayout.Builder builder = BindGroupLayout.builder().withUniform(UNIFORMS, UniformType.UNIFORM_BUFFER);
		for (String sampler : samplers) {
			builder.withUniform(sampler, UniformType.COMBINED_IMAGE_SAMPLER);
		}
		return builder.build();
	}

	@Override
	public String name() {
		return "Vectorius";
	}

	@Override
	public void upscale(Frame frame) {
		Target oldest = previous;
		previous = history;
		history = oldest;
		int width = frame.width();
		int height = frame.height();
		int smallWidth = frame.small().width;
		int smallHeight = frame.small().height;
		GpuTexture depth = frame.depth().texture();
		boolean fresh = previous.ensure(GpuFormat.RGBA16_FLOAT, width, height) | previousDepth.ensure(depth.getFormat(), smallWidth, smallHeight);
		expected.ensure(GpuFormat.RGBA16_FLOAT, smallWidth, smallHeight);
		history.ensure(GpuFormat.RGBA16_FLOAT, width, height);

		uniforms.rotate();
		GpuBuffer buffer = uniforms.currentBuffer();
		try (GpuBufferSlice.MappedView view = buffer.map(false, true)) {
			Std140Builder.intoBuffer(view.data())
				.putVec4(smallWidth, smallHeight, width, height)
				.putVec4(frame.jitter().x(), frame.jitter().y(), fresh || frame.reset() ? 1 : 0, 0)
				.putVec4(previousJitter.x(), previousJitter.y(), 0, 0);
		}
		previousJitter = frame.jitter();
		GpuSampler nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
		GpuSampler linear = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
		try (RenderPass pass = expectedPass.begin(expected.view())) {
			pass.setUniform(UNIFORMS, buffer);
			pass.setUniform("ColorSampler", frame.color(), nearest);
			pass.setUniform("DepthSampler", frame.depth(), nearest);
			pass.setUniform("PreviousDepthSampler", previousDepth.view(), nearest);
			pass.setUniform("VelocitySampler", frame.velocity(), nearest);
			pass.setUniform("HistorySampler", previous.view(), linear);
			pass.draw(3, 1, 0, 0);
		}
		try (RenderPass pass = upscalePass.begin(history.view())) {
			pass.setUniform(UNIFORMS, buffer);
			pass.setUniform("ColorSampler", frame.color(), nearest);
			pass.setUniform("DepthSampler", frame.depth(), nearest);
			pass.setUniform("VelocitySampler", frame.velocity(), nearest);
			pass.setUniform("ReactiveSampler", frame.reactive(), nearest);
			pass.setUniform("ExpectedSampler", expected.view(), nearest);
			pass.setUniform("HistorySampler", previous.view(), linear);
			pass.draw(3, 1, 0, 0);
		}
		RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(depth, previousDepth.texture(), 0, 0, 0, 0, 0, smallWidth, smallHeight);
		try (RenderPass pass = presentPass.begin(frame.output())) {
			pass.setUniform("ColorSampler", history.view(), nearest);
			pass.draw(3, 1, 0, 0);
		}
	}

	@Override
	public void close() {
		history.close();
		previous.close();
		expected.close();
		previousDepth.close();
		uniforms.close();
	}
}
