/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.render;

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
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.vectorius.Vectorius;
import dev.vectorius.compat.FullscreenPass;
import dev.vectorius.compat.dh.LodClouds;
import dev.vectorius.compat.dh.LodDepth;
import dev.vectorius.render.Target;
import net.minecraft.client.renderer.MappableRingBuffer;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

import java.util.List;

/** Makes one depth out of the level and the terrain Distant Horizons draws around it. */
final class LodPass implements AutoCloseable {
	private static final String UNIFORMS = "VectoriusLods";
	private static final float NEAR = 0.05F;

	private final FullscreenPass mergePass = new FullscreenPass("lod_depth", GpuFormat.R32_FLOAT, false,
		BindGroupLayout.builder().withUniform(UNIFORMS, UniformType.UNIFORM_BUFFER)
			.withUniform("DepthSampler", UniformType.COMBINED_IMAGE_SAMPLER).withUniform("LodSampler", UniformType.COMBINED_IMAGE_SAMPLER).build());
	private final FullscreenPass upscalePass = new FullscreenPass("lod_upscale_depth", GpuFormat.R32_FLOAT, false, layout("DepthSampler"));
	private final FullscreenPass cloudPass = new FullscreenPass("lod_clouds", GpuFormat.RG16_FLOAT, false, layout("DepthSampler", "LevelDepthSampler"));
	private final FullscreenPass expectedCloudPass = new FullscreenPass("lod_clouds_expected", GpuFormat.RGBA32_FLOAT, false, layout("DepthSampler", "LevelDepthSampler"));
	private final MappableRingBuffer uniforms = new MappableRingBuffer(() -> "Vectorius LODs", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE,
		new Std140SizeCalculator().putMat4f().putMat4f().putVec4().putVec4().putVec4().putVec4().get());
	private final Target depth = new Target("Vectorius depth with LODs");
	private final Target opaque = new Target("Vectorius opaque depth with LODs");
	private final Target forUpscaler = new Target("Vectorius upscaler depth");

	/** This frame, for the passes that come after. */
	record Drawn(LodPass pass, GpuTextureView depth, GpuTextureView opaque, GpuTextureView levelDepth, GpuTextureView levelOpaque, boolean clouds, float far) {
	}

	private static BindGroupLayout layout(String... samplers) {
		BindGroupLayout.Builder builder = BindGroupLayout.builder()
			.withUniform(FrameUniforms.NAME, UniformType.UNIFORM_BUFFER).withUniform(UNIFORMS, UniformType.UNIFORM_BUFFER);
		for (String sampler : samplers) {
			builder.withUniform(sampler, UniformType.COMBINED_IMAGE_SAMPLER);
		}
		return builder.build();
	}

	/** @param toClip position relative to the camera -> clip space of the level, moved like the frame was */
	Drawn merge(LodDepth lods, List<LodClouds.Layer> clouds, Matrix4fc toClip, double cameraY, GpuTextureView levelDepth, GpuTextureView levelOpaque, RenderTarget main) {
		Matrix4d levelToClip = new Matrix4d(toClip);
		float toFar = 1 / lods.far();
		float scale = 1 / (1 / NEAR - toFar);
		uniforms.rotate();
		try (GpuBufferSlice.MappedView view = uniforms.currentBuffer().map(false, true)) {
			Std140Builder builder = Std140Builder.intoBuffer(view.data())
				.putMat4f(new Matrix4f(levelToClip.mul(lods.toPosition(), new Matrix4d())))
				.putMat4f(new Matrix4f(levelToClip.invert()))
				.putVec4(RenderSystem.getDevice().getDeviceInfo().isZZeroToOne() ? 1 : 0, scale, -toFar * scale, clouds.size());
			for (int i = 0; i < LodClouds.MAX_LAYERS; i++) {
				if (i < clouds.size()) {
					LodClouds.Layer layer = clouds.get(i);
					builder.putVec4((float) (layer.bottom() - cameraY), (float) layer.x(), (float) layer.z(), 0);
				} else {
					builder.putVec4(0, 0, 0, 0);
				}
			}
		}
		merge(depth, levelDepth, lods.depth(), main);
		boolean same = levelDepth == levelOpaque && lods.depth() == lods.opaque();
		if (!same) {
			merge(opaque, levelOpaque, lods.opaque(), main);
		}
		return new Drawn(this, depth.view(), same ? depth.view() : opaque.view(), levelDepth, levelOpaque, !clouds.isEmpty(), lods.far());
	}

	private void merge(Target target, GpuTextureView level, GpuTextureView lods, RenderTarget main) {
		target.ensure(GpuFormat.R32_FLOAT, main.width, main.height);
		try (RenderPass pass = mergePass.begin(target.view())) {
			pass.setUniform(UNIFORMS, uniforms.currentBuffer());
			pass.setUniform("DepthSampler", level, VelocityRenderer.nearest());
			pass.setUniform("LodSampler", lods, VelocityRenderer.nearest());
			pass.draw(3, 1, 0, 0);
		}
	}

	/** The far plane of the level cuts through the middle of the terrain. */
	GpuTextureView upscalerDepth(GpuBuffer frame, GpuTextureView merged) {
		forUpscaler.ensure(GpuFormat.R32_FLOAT, merged.getWidth(0), merged.getHeight(0));
		try (RenderPass pass = upscalePass.begin(forUpscaler.view())) {
			pass.setUniform(FrameUniforms.NAME, frame);
			pass.setUniform(UNIFORMS, uniforms.currentBuffer());
			pass.setUniform("DepthSampler", merged, VelocityRenderer.nearest());
			pass.draw(3, 1, 0, 0);
		}
		return forUpscaler.view();
	}

	void drawClouds(GpuTextureView velocity, GpuBuffer frame, GpuTextureView merged, GpuTextureView level) {
		drawClouds(cloudPass, velocity, frame, merged, level);
	}

	/** Test hook. */
	void drawExpectedClouds(GpuTextureView expected, GpuBuffer frame, GpuTextureView merged, GpuTextureView level) {
		drawClouds(expectedCloudPass, expected, frame, merged, level);
	}

	private void drawClouds(FullscreenPass shader, GpuTextureView target, GpuBuffer frame, GpuTextureView merged, GpuTextureView level) {
		try (RenderPass pass = shader.begin(target)) {
			pass.setUniform(FrameUniforms.NAME, frame);
			pass.setUniform(UNIFORMS, uniforms.currentBuffer());
			pass.setUniform("DepthSampler", merged, VelocityRenderer.nearest());
			pass.setUniform("LevelDepthSampler", level, VelocityRenderer.nearest());
			pass.draw(3, 1, 0, 0);
		}
	}

	@Override
	public void close() {
		uniforms.close();
		depth.close();
		opaque.close();
		forUpscaler.close();
	}
}
