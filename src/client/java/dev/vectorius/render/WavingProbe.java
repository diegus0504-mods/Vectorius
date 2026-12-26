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
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.vectorius.compat.FullscreenPass;
import dev.vectorius.compat.Readback;
import dev.vectorius.compat.iris.ShaderMotion;

import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Test only: does the vector of waving terrain lead to the same spot of the same texture? */
public final class WavingProbe {
	private static final int WIDTH = ReprojectionProbe.WIDTH;
	private static final int HEIGHT = ReprojectionProbe.HEIGHT;
	/** In pixels per frame. */
	private static final float MOVING = 0.5F;

	/** Counts of pixels, {@code moving}: the pack moved them. {@code hidden} includes the {@code fine} ones, too small for the last frame to be sure of. The last two are only about water and the like. */
	public record Sample(int checked, int right, int hidden, int moving, int movingRight, int movingHidden, int movingWithout, int movingPushed, int fine,
		int translucent, int translucentRight, byte[] map) {
	}

	private final FullscreenPass pass = new FullscreenPass("probe_waving", GpuFormat.RGBA32_FLOAT, false,
		VelocityRenderer.layout("VelocitySampler", "DepthSampler", "TranslucentMotionSampler", "OpaqueMotionSampler",
			"PreviousTranslucentMotionSampler", "PreviousOpaqueMotionSampler",
			"TranslucentMarksSampler", "OpaqueMarksSampler", "PreviousTranslucentMarksSampler", "PreviousOpaqueMarksSampler",
			"TranslucentSlopesSampler", "OpaqueSlopesSampler", "PreviousTranslucentSlopesSampler", "PreviousOpaqueSlopesSampler"));
	private final Target previousTranslucent = new Target("Vectorius previous translucent motion");
	private final Target previousOpaque = new Target("Vectorius previous opaque motion");
	private final Target previousTranslucentMarks = new Target("Vectorius previous translucent marks");
	private final Target previousOpaqueMarks = new Target("Vectorius previous opaque marks");
	private final Target previousTranslucentSlopes = new Target("Vectorius previous translucent slopes");
	private final Target previousOpaqueSlopes = new Target("Vectorius previous opaque slopes");
	private final Target result = new Target("Vectorius waving probe");
	private final List<Sample> samples = Collections.synchronizedList(new ArrayList<>());

	void run(GpuBuffer frame, GpuTextureView velocity, GpuTextureView depth, ShaderMotion motion, RenderTarget main) {
		boolean fresh = previousTranslucent.ensure(motion.translucent().texture().getFormat(), main.width, main.height)
			| previousOpaque.ensure(motion.opaque().texture().getFormat(), main.width, main.height)
			| previousTranslucentMarks.ensure(motion.marks().translucent().texture().getFormat(), main.width, main.height)
			| previousTranslucentSlopes.ensure(motion.marks().translucentSlopes().texture().getFormat(), main.width, main.height)
			| previousOpaqueSlopes.ensure(motion.marks().opaqueSlopes().texture().getFormat(), main.width, main.height)
			| previousOpaqueMarks.ensure(motion.marks().opaque().texture().getFormat(), main.width, main.height);
		if (!fresh) {
			result.ensure(GpuFormat.RGBA32_FLOAT, WIDTH, HEIGHT);
			try (RenderPass renderPass = pass.begin(result.view())) {
				renderPass.setUniform(FrameUniforms.NAME, frame);
				renderPass.setUniform("VelocitySampler", velocity, VelocityRenderer.nearest());
				renderPass.setUniform("DepthSampler", depth, VelocityRenderer.nearest());
				renderPass.setUniform("TranslucentMotionSampler", motion.translucent(), VelocityRenderer.nearest());
				renderPass.setUniform("OpaqueMotionSampler", motion.opaque(), VelocityRenderer.nearest());
				renderPass.setUniform("PreviousTranslucentMotionSampler", previousTranslucent.view(), VelocityRenderer.nearest());
				renderPass.setUniform("PreviousOpaqueMotionSampler", previousOpaque.view(), VelocityRenderer.nearest());
				renderPass.setUniform("TranslucentMarksSampler", motion.marks().translucent(), VelocityRenderer.nearest());
				renderPass.setUniform("OpaqueMarksSampler", motion.marks().opaque(), VelocityRenderer.nearest());
				renderPass.setUniform("PreviousTranslucentMarksSampler", previousTranslucentMarks.view(), VelocityRenderer.nearest());
				renderPass.setUniform("PreviousOpaqueMarksSampler", previousOpaqueMarks.view(), VelocityRenderer.nearest());
				renderPass.setUniform("TranslucentSlopesSampler", motion.marks().translucentSlopes(), VelocityRenderer.nearest());
				renderPass.setUniform("OpaqueSlopesSampler", motion.marks().opaqueSlopes(), VelocityRenderer.nearest());
				renderPass.setUniform("PreviousTranslucentSlopesSampler", previousTranslucentSlopes.view(), VelocityRenderer.nearest());
				renderPass.setUniform("PreviousOpaqueSlopesSampler", previousOpaqueSlopes.view(), VelocityRenderer.nearest());
				renderPass.draw(3, 1, 0, 0);
			}
			GpuBuffer readback = RenderSystem.getDevice().createBuffer(() -> "Vectorius waving readback",
				GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, (long) WIDTH * HEIGHT * 16);
			Readback.copy(RenderSystem.getDevice().createCommandEncoder(), result.texture(), readback, () -> {
				try (readback; GpuBufferSlice.MappedView view = readback.map(true, false)) {
					samples.add(summarize(view.data().order(ByteOrder.nativeOrder()).asFloatBuffer()));
				}
			});
		}
		keep(motion.translucent().texture(), previousTranslucent, main);
		keep(motion.opaque().texture(), previousOpaque, main);
		keep(motion.marks().translucent().texture(), previousTranslucentMarks, main);
		keep(motion.marks().opaque().texture(), previousOpaqueMarks, main);
		keep(motion.marks().translucentSlopes().texture(), previousTranslucentSlopes, main);
		keep(motion.marks().opaqueSlopes().texture(), previousOpaqueSlopes, main);
	}

	private static void keep(GpuTexture now, Target previous, RenderTarget main) {
		RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(now, previous.texture(), 0, 0, 0, 0, 0, main.width, main.height);
	}

	private static Sample summarize(FloatBuffer data) {
		int[] n = new int[11];
		// 0 not checked, 1 right, 6 right and moving, 2 hidden before, 8 too fine, 3 wrong
		byte[] map = new byte[WIDTH * HEIGHT];
		for (int i = 0; i < map.length; i++) {
			float kind = data.get(i * 4 + 3);
			if (kind < 0.5F) {
				continue;
			}
			int bits = (int) data.get(i * 4);
			boolean right = (bits & 1) != 0;
			boolean fine = (bits & 16) != 0;
			boolean hidden = (bits & 8) != 0 || fine;
			boolean moving = data.get(i * 4 + 1) > MOVING;
			n[0]++;
			n[1] += right ? 1 : 0;
			n[2] += hidden ? 1 : 0;
			if (moving) {
				n[3]++;
				n[4] += right ? 1 : 0;
				n[5] += hidden ? 1 : 0;
				n[6] += (bits & 2) != 0 ? 1 : 0;
				n[7] += (bits & 4) != 0 ? 1 : 0;
				n[10] += fine ? 1 : 0;
				if (kind > 1.5F && !hidden) {
					n[8]++;
					n[9] += right ? 1 : 0;
				}
			}
			map[i] = (byte) (right ? moving ? 6 : 1 : fine ? 8 : hidden ? 2 : 3);
		}
		return new Sample(n[0], n[1], n[2], n[3], n[4], n[5], n[6], n[7], n[10], n[8], n[9], map);
	}

	public List<Sample> drain() {
		synchronized (samples) {
			List<Sample> copy = List.copyOf(samples);
			samples.clear();
			return copy;
		}
	}
}
