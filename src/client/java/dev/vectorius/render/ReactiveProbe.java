/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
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
import java.util.function.Consumer;

/** Test only: does the reactive mask cover the pixels where following the vector gives another color? */
public final class ReactiveProbe {
	private static final int WIDTH = ReprojectionProbe.WIDTH;
	private static final int HEIGHT = ReprojectionProbe.HEIGHT;
	/** Differences below this are not visible. */
	private static final float WRONG = 0.06F;
	private static final float MARKED = 0.25F;

	/**
	 * Counts of pixels. {@code wrong}: another color than the last frame promised. {@code picture}: what the
	 * mask that only compares pictures would mark. {@code weather}: rain or snow, known from its geometry.
	 */
	public record Sample(int checked, int wrong, int marked, int wrongMarked, int picture, int wrongPicture,
		int weather, int wrongWeather, int wrongWeatherPicture, double error, double errorMarked, byte[] map) {
	}

	private final FullscreenPass pass = new FullscreenPass("probe_reactive", GpuFormat.RGBA32_FLOAT, false,
		VelocityRenderer.layout("VelocitySampler", "ColorSampler", "PreviousColorSampler", "ReactiveSampler", "PictureSampler", "WeatherSampler", "PreviousWeatherSampler"));
	private final Target picture = new Target("Vectorius reactive from the picture");
	private final Target result = new Target("Vectorius reactive probe");
	private final List<Sample> samples = Collections.synchronizedList(new ArrayList<>());
	private FrameUniforms uniforms;

	FrameUniforms uniforms() {
		if (uniforms == null) {
			uniforms = new FrameUniforms();
		}
		return uniforms;
	}

	void run(GpuBuffer frame, GpuTextureView velocity, GpuTextureView color, GpuTextureView before, GpuTextureView reactive,
		GpuTextureView weather, GpuTextureView previousWeather, Consumer<Target> drawPicture, RenderTarget main) {
		picture.ensure(GpuFormat.R8_UNORM, main.width, main.height);
		drawPicture.accept(picture);
		result.ensure(GpuFormat.RGBA32_FLOAT, WIDTH, HEIGHT);
		try (RenderPass renderPass = pass.begin(result.view())) {
			renderPass.setUniform(FrameUniforms.NAME, frame);
			renderPass.setUniform("VelocitySampler", velocity, VelocityRenderer.nearest());
			renderPass.setUniform("ColorSampler", color, VelocityRenderer.nearest());
			renderPass.setUniform("PreviousColorSampler", before, VelocityRenderer.linear());
			renderPass.setUniform("ReactiveSampler", reactive, VelocityRenderer.nearest());
			renderPass.setUniform("PictureSampler", picture.view(), VelocityRenderer.nearest());
			renderPass.setUniform("WeatherSampler", weather, VelocityRenderer.nearest());
			renderPass.setUniform("PreviousWeatherSampler", previousWeather, VelocityRenderer.linear());
			renderPass.draw(3, 1, 0, 0);
		}
		GpuBuffer readback = RenderSystem.getDevice().createBuffer(() -> "Vectorius reactive readback",
			GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, (long) WIDTH * HEIGHT * 16);
		Readback.copy(RenderSystem.getDevice().createCommandEncoder(), result.texture(), readback, () -> {
			try (readback; GpuBufferSlice.MappedView view = readback.map(true, false)) {
				samples.add(summarize(view.data().order(ByteOrder.nativeOrder()).asFloatBuffer()));
			}
		});
	}

	private static Sample summarize(FloatBuffer data) {
		int[] n = new int[9];
		double error = 0;
		double errorMarked = 0;
		// 0 not checked, 1 fine, 6 marked and wrong, 3 wrong and not marked, 2 marked for nothing
		byte[] map = new byte[WIDTH * HEIGHT];
		for (int i = 0; i < map.length; i++) {
			float kind = data.get(i * 4 + 3);
			if (kind < 0.5F) {
				continue;
			}
			float miss = data.get(i * 4);
			boolean wrong = miss > WRONG;
			boolean marked = data.get(i * 4 + 1) > MARKED;
			boolean seen = data.get(i * 4 + 2) > MARKED;
			boolean weather = kind > 1.5F;
			n[0]++;
			n[1] += wrong ? 1 : 0;
			n[2] += marked ? 1 : 0;
			n[3] += wrong && marked ? 1 : 0;
			n[4] += seen ? 1 : 0;
			n[5] += wrong && seen ? 1 : 0;
			n[6] += weather ? 1 : 0;
			n[7] += wrong && weather ? 1 : 0;
			n[8] += wrong && weather && seen ? 1 : 0;
			if (wrong) {
				error += miss;
				errorMarked += marked ? miss : 0;
			}
			map[i] = (byte) (wrong ? marked ? 6 : 3 : marked ? 2 : 1);
		}
		return new Sample(n[0], n[1], n[2], n[3], n[4], n[5], n[6], n[7], n[8], error, errorMarked, map);
	}

	public List<Sample> drain() {
		synchronized (samples) {
			List<Sample> copy = List.copyOf(samples);
			samples.clear();
			return copy;
		}
	}
}
