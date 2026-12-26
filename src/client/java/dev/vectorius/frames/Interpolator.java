/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.frames;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import dev.vectorius.compat.FullscreenPass;
import dev.vectorius.compat.MovedQuadsPass;
import dev.vectorius.render.Target;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

/**
 * The one of this mod. The vectors say where everything of this frame was, so each thing is put halfway; what this frame
 * hides but the last one showed goes on as it was going. Works with both graphics APIs.
 */
final class Interpolator implements Generator {
	private static final Vector4f NOTHING = new Vector4f(0);

	private final MovedQuadsPass scatterPass = MovedQuadsPass.points("frame_scatter", "frame_scatter", GpuFormat.RGBA16_FLOAT, FrameMotion.layout("MotionSampler"));
	private final MovedQuadsPass scatterBeforePass = MovedQuadsPass.points("frame_scatter", "frame_scatter_before", GpuFormat.RGBA16_FLOAT, FrameMotion.layout("MotionSampler"));
	private final FullscreenPass middlePass = new FullscreenPass("frame_middle", GpuFormat.RGBA8_UNORM, false,
		FrameMotion.layout("ColorSampler", "PreviousColorSampler", "MotionSampler", "PreviousMotionSampler", "ScatterSampler", "PreviousScatterSampler"));

	private final Target scatter = new Target("Vectorius halfway");
	private final Target previousScatter = new Target("Vectorius previous halfway");
	private final Target scatterDepth = new Target("Vectorius halfway depth");
	private final Target previousPicture = new Target("Vectorius previous picture");
	private final Target middle = new Target("Vectorius middle picture");

	@Override
	public String name() {
		return "Vectorius";
	}

	@Override
	public @Nullable Target draw(RenderTarget main, FrameMotion motion) {
		int width = main.width;
		int height = main.height;
		GpuFormat format = main.getColorTexture().getFormat();
		boolean drawn = !previousPicture.ensure(format, width, height) && motion.continues();
		if (drawn) {
			middle.ensure(format, width, height);
			scatter(scatterPass, scatter, motion, motion.current(), width, height);
			scatter(scatterBeforePass, previousScatter, motion, motion.previous(), width, height);
			GpuSampler nearest = FrameMotion.nearest();
			GpuSampler linear = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
			try (RenderPass pass = middlePass.begin(middle.view())) {
				pass.setUniform(FrameMotion.UNIFORMS, motion.uniforms());
				pass.setUniform("ColorSampler", main.getColorTextureView(), linear);
				pass.setUniform("PreviousColorSampler", previousPicture.view(), linear);
				pass.setUniform("MotionSampler", motion.current().view(), nearest);
				pass.setUniform("PreviousMotionSampler", motion.previous().view(), nearest);
				pass.setUniform("ScatterSampler", scatter.view(), nearest);
				pass.setUniform("PreviousScatterSampler", previousScatter.view(), nearest);
				pass.draw(3, 1, 0, 0);
			}
		}
		RenderSystem.getDevice().createCommandEncoder()
			.copyTextureToTexture(main.getColorTexture(), previousPicture.texture(), 0, 0, 0, 0, 0, width, height);
		return drawn ? middle : null;
	}

	private void scatter(MovedQuadsPass how, Target to, FrameMotion motion, Target from, int width, int height) {
		int columns = (width + 1) / 2;
		int rows = (height + 1) / 2;
		to.ensure(GpuFormat.RGBA16_FLOAT, columns, rows);
		scatterDepth.ensure(GpuFormat.D32_FLOAT, columns, rows);
		RenderSystem.getDevice().createCommandEncoder().clearColorTexture(to.texture(), NOTHING);
		try (RenderPass pass = how.begin(to.view(), scatterDepth.view())) {
			pass.setUniform(FrameMotion.UNIFORMS, motion.uniforms());
			pass.setUniform("MotionSampler", from.view(), FrameMotion.nearest());
			pass.draw(columns * rows, 1, 0, 0);
		}
	}

	@Override
	public void close() {
		for (Target target : new Target[] {scatter, previousScatter, scatterDepth, previousPicture, middle}) {
			target.close();
		}
	}
}
