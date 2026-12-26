/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.vectorius.compat.FullscreenPass;
import dev.vectorius.compat.Readback;

import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Test only: through glass and water, how well does each possible vector explain the picture of the last frame? */
public final class TranslucencyProbe {
	private static final int WIDTH = ReprojectionProbe.WIDTH;
	private static final int HEIGHT = ReprojectionProbe.HEIGHT;

	/** Summed color errors of each vector where the two differ; {@code best} takes the better one in every pixel. */
	public record Sample(int translucent, int different, int choseBehind, double surface, double behind, double chosen, double best) {
	}

	private final FullscreenPass pass = new FullscreenPass("probe_translucent", GpuFormat.RGBA32_FLOAT, false,
		VelocityRenderer.layout("SurfaceSampler", "BehindSampler", "VelocitySampler", "DepthSampler", "OpaqueDepthSampler", "ColorSampler", "PreviousColorSampler"));
	private final Target result = new Target("Vectorius translucency probe");
	private final List<Sample> samples = Collections.synchronizedList(new ArrayList<>());

	void run(GpuBuffer frame, GpuTextureView surface, GpuTextureView behind, GpuTextureView velocity, GpuTextureView depth,
		GpuTextureView opaque, GpuTextureView color, GpuTextureView previousColor) {
		result.ensure(GpuFormat.RGBA32_FLOAT, WIDTH, HEIGHT);
		try (RenderPass renderPass = pass.begin(result.view())) {
			renderPass.setUniform(FrameUniforms.NAME, frame);
			renderPass.setUniform("SurfaceSampler", surface, VelocityRenderer.nearest());
			renderPass.setUniform("BehindSampler", behind, VelocityRenderer.nearest());
			renderPass.setUniform("VelocitySampler", velocity, VelocityRenderer.nearest());
			renderPass.setUniform("DepthSampler", depth, VelocityRenderer.nearest());
			renderPass.setUniform("OpaqueDepthSampler", opaque, VelocityRenderer.nearest());
			renderPass.setUniform("ColorSampler", color, VelocityRenderer.nearest());
			renderPass.setUniform("PreviousColorSampler", previousColor, VelocityRenderer.linear());
			renderPass.draw(3, 1, 0, 0);
		}
		GpuBuffer readback = RenderSystem.getDevice().createBuffer(() -> "Vectorius translucency readback",
			GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, (long) WIDTH * HEIGHT * 16);
		Readback.copy(RenderSystem.getDevice().createCommandEncoder(), result.texture(), readback, () -> {
			try (readback; GpuBufferSlice.MappedView view = readback.map(true, false)) {
				samples.add(summarize(view.data().order(ByteOrder.nativeOrder()).asFloatBuffer()));
			}
		});
	}

	private static Sample summarize(FloatBuffer data) {
		int translucent = 0;
		int different = 0;
		int choseBehind = 0;
		double[] errors = new double[4];
		for (int i = 0; i < WIDTH * HEIGHT * 4; i += 4) {
			float kind = data.get(i + 3);
			if (kind < 0.5F) {
				continue;
			}
			translucent++;
			if (kind > 1.5F) {
				different++;
				choseBehind += kind > 2.5F ? 1 : 0;
				errors[0] += data.get(i);
				errors[1] += data.get(i + 1);
				errors[2] += data.get(i + 2);
				errors[3] += Math.min(data.get(i), data.get(i + 1));
			}
		}
		return new Sample(translucent, different, choseBehind, errors[0], errors[1], errors[2], errors[3]);
	}

	public List<Sample> drain() {
		synchronized (samples) {
			List<Sample> copy = List.copyOf(samples);
			samples.clear();
			return copy;
		}
	}
}
