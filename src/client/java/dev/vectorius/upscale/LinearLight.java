/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.upscale;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.vectorius.compat.FullscreenPass;
import dev.vectorius.render.Target;

/**
 * Has an upscaler work with light instead of with the numbers the screen is told, as AMD and Intel ask for. Mixing
 * those numbers makes thin things in front of the sky too dark.
 */
final class LinearLight implements Scaler {
	private static final GpuFormat FORMAT = GpuFormat.RGBA16_FLOAT;

	private final FullscreenPass toLinear = new FullscreenPass("to_linear", FORMAT, false, layout());
	private final FullscreenPass toScreen = new FullscreenPass("to_srgb", GpuFormat.RGBA8_UNORM, false, layout());
	private final Target color = new Target("Vectorius small light");
	private final Target result = new Target("Vectorius upscaled light");
	private final Scaler scaler;

	LinearLight(Scaler scaler) {
		this.scaler = scaler;
	}

	private static BindGroupLayout layout() {
		return BindGroupLayout.builder().withUniform("ColorSampler", UniformType.COMBINED_IMAGE_SAMPLER).build();
	}

	@Override
	public String name() {
		return scaler.name();
	}

	@Override
	public void upscale(Frame frame) {
		color.ensure(FORMAT, frame.small().width, frame.small().height);
		result.ensure(FORMAT, frame.width(), frame.height());
		draw(toLinear, frame.color(), color.view());
		scaler.upscale(new Frame(frame.small(), color.view(), result.view(), frame.depth(), frame.velocity(), frame.reactive(), frame.jitter(), frame.reset(),
			frame.milliseconds(), frame.verticalFov(), frame.near(), frame.far()));
		draw(toScreen, result.view(), frame.output());
	}

	private static void draw(FullscreenPass pass, GpuTextureView from, GpuTextureView to) {
		try (RenderPass drawing = pass.begin(to)) {
			drawing.setUniform("ColorSampler", from, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
			drawing.draw(3, 1, 0, 0);
		}
	}

	@Override
	public void close() {
		scaler.close();
		color.close();
		result.close();
	}
}
