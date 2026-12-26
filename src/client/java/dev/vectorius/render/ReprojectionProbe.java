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
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.vectorius.compat.FullscreenPass;
import dev.vectorius.compat.MovedQuadsPass;
import dev.vectorius.compat.Readback;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Measures, on a grid of screen positions, whether each vector lands on the same surface in the previous frame. */
public final class ReprojectionProbe {
	public static final int WIDTH = 427;
	public static final int HEIGHT = 240;

	/**
	 * Counts of positions. {@code hidden}: the vector lands on something nearer, so the surface was
	 * covered in the previous frame and no vector could be right. The hand is counted apart.
	 * {@code lod}: the part of the scenery that Distant Horizons drew.
	 */
	public record Sample(int scenery, int right, int hidden, int rightWithout, int rightPushed, int hiddenPushed,
		int hand, int handRight,
		int object, int objectRight, int objectHidden, int objectPushed, int objectHiddenPushed, int newborn, int geometryOnly, int lod, int lodRight, int lodHidden, int lodPushed,
		double medianSpeed, byte[] map) {
	}

	/** Summed color errors: following the vector, and following it 1 px off. */
	public record ColorSample(double scenery, double sceneryPushed, double object, double objectPushed, int moving) {
	}

	private final FullscreenPass pass = new FullscreenPass("probe", GpuFormat.RGBA32_FLOAT, false,
		VelocityRenderer.layout("VelocitySampler", "DepthSampler", "LevelDepthSampler", "PreviousDepthSampler", "ObjectDepthSampler", "FrontSampler", "BackSampler"));
	private final MovedQuadsPass expectedPass = new MovedQuadsPass("object_expected_depth", GpuFormat.RGBA32_FLOAT, VelocityRenderer.layout("DepthSampler"));
	private final MovedQuadsPass expectedCloudPass = MovedQuadsPass.clouds("object_expected_depth", GpuFormat.RGBA32_FLOAT, VelocityRenderer.layout("DepthSampler"));
	private final Target passDepth = new Target("Vectorius probe pass depth");
	private final Target objectDepth = new Target("Vectorius object depth");
	private final MovedQuadsPass newPass = new MovedQuadsPass("object_new", GpuFormat.RGBA32_FLOAT, VelocityRenderer.layout("DepthSampler"));
	private final FullscreenPass colorPass = new FullscreenPass("probe_color", GpuFormat.RGBA32_FLOAT, false,
		VelocityRenderer.layout("VelocitySampler", "ColorSampler", "PreviousColorSampler", "ObjectDepthSampler"));
	private final Target previousColor = new Target("Vectorius previous color");
	private final Target colorResult = new Target("Vectorius color probe");
	private final List<ColorSample> colorSamples = Collections.synchronizedList(new ArrayList<>());
	private final MovedQuadsPass geometryPass = new MovedQuadsPass("object_geometry", GpuFormat.R32_FLOAT, VelocityRenderer.layout("FrontSampler"));
	private final Target front = new Target("Vectorius previous object geometry");
	private final Target back = new Target("Vectorius previous object geometry behind cutouts");
	private final FullscreenPass rememberPass = new FullscreenPass("probe_depth", GpuFormat.R32_FLOAT, false, VelocityRenderer.layout("DepthSampler"));
	private final Target previousDepth = new Target("Vectorius previous depth");
	private final Target result = new Target("Vectorius probe");
	private final List<Sample> samples = Collections.synchronizedList(new ArrayList<>());

	void run(GpuBuffer frame, GpuTextureView velocity, GpuTextureView depthView, GpuTextureView levelDepth,
		LodPass.@Nullable Drawn lods, @Nullable MovedQuads objects,
		VelocityRenderer.@Nullable CloudPass clouds, VelocityRenderer.@Nullable HandPass hand, RenderTarget main) {
		CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
		back.ensure(GpuFormat.R32_FLOAT, main.width, main.height);
		front.ensure(GpuFormat.R32_FLOAT, main.width, main.height);
		boolean fresh = previousDepth.ensure(GpuFormat.R32_FLOAT, main.width, main.height);
		result.ensure(GpuFormat.RGBA32_FLOAT, WIDTH, HEIGHT);

		objectDepth.ensure(GpuFormat.RGBA32_FLOAT, main.width, main.height);
		passDepth.ensure(GpuFormat.D32_FLOAT, main.width, main.height);
		encoder.clearColorTexture(objectDepth.texture(), new Vector4f(0));
		if (clouds != null) {
			try (RenderPass renderPass = expectedCloudPass.begin(objectDepth.view(), passDepth.view())) {
				renderPass.setUniform(FrameUniforms.NAME, clouds.uniforms());
				renderPass.setUniform("DepthSampler", depthView, VelocityRenderer.nearest());
				clouds.clouds().draw(renderPass);
			}
		}
		if (lods != null && lods.clouds()) {
			lods.pass().drawExpectedClouds(objectDepth.view(), frame, depthView, levelDepth);
		}
		if (objects != null) {
			markObjects(objects, frame, frame, depthView);
		}
		if (hand != null) {
			markObjects(hand.quads(), hand.uniforms(), hand.fresh(), depthView);
		}

		if (!fresh) {
			compareColors(encoder, frame, velocity, main);
			try (RenderPass renderPass = pass.begin(result.view())) {
				renderPass.setUniform(FrameUniforms.NAME, frame);
				renderPass.setUniform("VelocitySampler", velocity, VelocityRenderer.nearest());
				renderPass.setUniform("DepthSampler", depthView, VelocityRenderer.nearest());
				renderPass.setUniform("LevelDepthSampler", levelDepth, VelocityRenderer.nearest());
				renderPass.setUniform("FrontSampler", front.view(), VelocityRenderer.nearest());
				renderPass.setUniform("BackSampler", back.view(), VelocityRenderer.nearest());
				renderPass.setUniform("PreviousDepthSampler", previousDepth.view(), VelocityRenderer.nearest());
				renderPass.setUniform("ObjectDepthSampler", objectDepth.view(), VelocityRenderer.nearest());
				renderPass.draw(3, 1, 0, 0);
			}
			GpuBuffer readback = RenderSystem.getDevice().createBuffer(() -> "Vectorius probe readback",
				GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, (long) WIDTH * HEIGHT * 16);
			Readback.copy(encoder, result.texture(), readback, () -> {
				try (readback; GpuBufferSlice.MappedView view = readback.map(true, false)) {
					samples.add(summarize(view.data().order(ByteOrder.nativeOrder()).asFloatBuffer()));
				}
			});
		}

		// Record this frame's geometry independently of next frame's vertex pairing.
		// A transparent part of one quad can cover another, so keep two layers.
		encoder.clearColorTexture(front.texture(), new Vector4f(0));
		encoder.clearColorTexture(back.texture(), new Vector4f(0));
		if (objects != null && (!objects.isEmpty() || objects.hasNew())) {
			recordLayer(frame, objects, front, back);
			recordLayer(frame, objects, back, front);
		}
		previousColor.ensure(main.getColorTexture().getFormat(), main.width, main.height);
		encoder.copyTextureToTexture(main.getColorTexture(), previousColor.texture(), 0, 0, 0, 0, 0, main.width, main.height);
		try (RenderPass renderPass = rememberPass.begin(previousDepth.view())) {
			renderPass.setUniform(FrameUniforms.NAME, frame);
			renderPass.setUniform("DepthSampler", depthView, VelocityRenderer.nearest());
			renderPass.draw(3, 1, 0, 0);
		}
	}

	private void markObjects(MovedQuads objects, GpuBuffer frame, GpuBuffer fresh, GpuTextureView depthView) {
		if (!objects.isEmpty()) {
			try (RenderPass renderPass = expectedPass.begin(objectDepth.view(), passDepth.view())) {
				renderPass.setUniform(FrameUniforms.NAME, frame);
				renderPass.setUniform("DepthSampler", depthView, VelocityRenderer.nearest());
				objects.draw(renderPass);
			}
		}
		if (objects.hasNew()) {
			try (RenderPass renderPass = newPass.begin(objectDepth.view(), passDepth.view())) {
				renderPass.setUniform(FrameUniforms.NAME, fresh);
				renderPass.setUniform("DepthSampler", depthView, VelocityRenderer.nearest());
				objects.drawNew(renderPass);
			}
		}
	}

	private void recordLayer(GpuBuffer frame, MovedQuads objects, Target layer, Target nearer) {
		try (RenderPass renderPass = geometryPass.begin(layer.view(), passDepth.view())) {
			renderPass.setUniform(FrameUniforms.NAME, frame);
			renderPass.setUniform("FrontSampler", nearer.view(), VelocityRenderer.nearest());
			if (!objects.isEmpty()) {
				objects.draw(renderPass);
			}
			if (objects.hasNew()) {
				objects.drawNew(renderPass);
			}
		}
	}

	private void compareColors(CommandEncoder encoder, GpuBuffer frame, GpuTextureView velocity, RenderTarget main) {
		if (previousColor.view() == null) {
			return;
		}
		GpuSampler linear = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
		colorResult.ensure(GpuFormat.RGBA32_FLOAT, WIDTH, HEIGHT);
		try (RenderPass renderPass = colorPass.begin(colorResult.view())) {
			renderPass.setUniform(FrameUniforms.NAME, frame);
			renderPass.setUniform("VelocitySampler", velocity, VelocityRenderer.nearest());
			renderPass.setUniform("ColorSampler", main.getColorTextureView(), VelocityRenderer.nearest());
			renderPass.setUniform("PreviousColorSampler", previousColor.view(), linear);
			renderPass.setUniform("ObjectDepthSampler", objectDepth.view(), VelocityRenderer.nearest());
			renderPass.draw(3, 1, 0, 0);
		}
		GpuBuffer readback = RenderSystem.getDevice().createBuffer(() -> "Vectorius color readback",
			GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, (long) WIDTH * HEIGHT * 16);
		Readback.copy(encoder, colorResult.texture(), readback, () -> {
			try (readback; GpuBufferSlice.MappedView view = readback.map(true, false)) {
				FloatBuffer data = view.data().order(ByteOrder.nativeOrder()).asFloatBuffer();
				double[] sums = new double[4];
				int moving = 0;
				for (int i = 0; i < WIDTH * HEIGHT; i++) {
					if (data.get(i * 4 + 3) > 0.5F) {
						int at = data.get(i * 4 + 2) > 1 ? 2 : 0;
						moving += at / 2;
						sums[at] += data.get(i * 4);
						sums[at + 1] += data.get(i * 4 + 1);
					}
				}
				colorSamples.add(new ColorSample(sums[0], sums[1], sums[2], sums[3], moving));
			}
		});
	}

	private static Sample summarize(FloatBuffer data) {
		int[] n = new int[19];
		List<Float> speeds = new ArrayList<>();
		// 0 not checked, 1 right, 2 hidden before, 3 wrong, 4 hand right, 5 hand wrong, 6 object right, 7 object wrong, 8 new
		byte[] map = new byte[WIDTH * HEIGHT];
		for (int i = 0; i < map.length; i++) {
			if (data.get(i * 4 + 3) < 0.5F) {
				continue;
			}
			int bits = Math.round(data.get(i * 4));
			boolean right = (bits & 1) != 0;
			if (data.get(i * 4 + 2) > 2.5F) {
				n[13]++;
				map[i] = 8;
				continue;
			}
			if (data.get(i * 4 + 2) > 1.5F) {
				n[8]++;
				n[9] += right ? 1 : 0;
				n[14] += (bits & 32) != 0 ? 1 : 0;
				n[10] += (bits & 8) != 0 ? 1 : 0;
				n[11] += (bits & 4) != 0 ? 1 : 0;
				n[12] += (bits & 16) != 0 ? 1 : 0;
				map[i] = (byte) (right ? 6 : (bits & 8) != 0 ? 2 : 7);
				continue;
			}
			if (data.get(i * 4 + 2) > 0.5F) {
				n[6]++;
				n[7] += right ? 1 : 0;
				map[i] = (byte) (right ? 4 : 5);
				continue;
			}
			boolean hidden = (bits & 8) != 0;
			n[0]++;
			n[1] += right ? 1 : 0;
			n[2] += hidden ? 1 : 0;
			n[3] += (bits & 2) != 0 ? 1 : 0;
			n[4] += (bits & 4) != 0 ? 1 : 0;
			n[5] += (bits & 16) != 0 ? 1 : 0;
			if (data.get(i * 4 + 3) > 1.5F) {
				n[15]++;
				n[16] += right ? 1 : 0;
				n[17] += hidden ? 1 : 0;
				n[18] += (bits & 4) != 0 ? 1 : 0;
			}
			map[i] = (byte) (right ? 1 : hidden ? 2 : 3);
			speeds.add(data.get(i * 4 + 1));
		}
		Collections.sort(speeds);
		return new Sample(n[0], n[1], n[2], n[3], n[4], n[5], n[6], n[7],
			n[8], n[9], n[10], n[11], n[12], n[13], n[14], n[15], n[16], n[17], n[18], speeds.isEmpty() ? 0 : speeds.get(speeds.size() / 2), map);
	}

	public List<ColorSample> drainColors() {
		synchronized (colorSamples) {
			List<ColorSample> copy = List.copyOf(colorSamples);
			colorSamples.clear();
			return copy;
		}
	}

	public List<Sample> drain() {
		synchronized (samples) {
			List<Sample> copy = List.copyOf(samples);
			samples.clear();
			return copy;
		}
	}
}
