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
import dev.vectorius.compat.Readback;
import dev.vectorius.core.CameraFrame;
import dev.vectorius.core.CloudSheet;
import dev.vectorius.upscale.Jitter;
import net.minecraft.client.renderer.MappableRingBuffer;
import org.joml.Matrix4d;
import org.joml.Vector3d;
import org.jspecify.annotations.Nullable;

import java.nio.ByteOrder;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Vectors for the clouds a shader pack paints on the sky, out of the pictures alone. From one frame to the next they
 * move less than the noise they are drawn with, so each frame is compared with one from a while ago.
 */
final class SkyFlow implements AutoCloseable {
	private static final String UNIFORMS = "VectoriusSky";
	private static final int WIDTH = CloudSheet.TILES_X * 3;
	private static final int HEIGHT = CloudSheet.TILES_Y;
	/** More than the GPU is ever behind. */
	private static final int MAX_WAITING = 4;
	private static final int REMEMBERED = 16;
	/** How far from where they are expected the comparison still finds clouds, in small pixels. */
	private static final double REACH = 3;
	/** Clouds closer than this are rare, before anything is known about them. */
	private static final double LOW = 100;

	/** A small picture of the sky, and where from and when it was taken. */
	private static final class Memory {
		final Target picture = new Target("Vectorius small sky");
		@Nullable CameraFrame camera;
		Jitter jitter = Jitter.NONE;
		long time;
	}

	private final FullscreenPass smallPass = new FullscreenPass("sky_small", GpuFormat.RG16_FLOAT, false, layout("DepthSampler", "ColorSampler"));
	private final FullscreenPass flowPass = new FullscreenPass("sky_flow", GpuFormat.RGBA32_FLOAT, false, layout(UNIFORMS, "SmallSampler", "OldSampler"));
	private final FullscreenPass velocityPass = new FullscreenPass("sky_velocity", GpuFormat.RG16_FLOAT, false,
		layout(UNIFORMS, "DepthSampler", "SmallSampler", "OldSampler"));
	private final MappableRingBuffer uniforms = new MappableRingBuffer(() -> "Vectorius sky", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE,
		new Std140SizeCalculator().putMat4f().putMat4f().putMat4f().putVec4().putVec4().putVec4().get());
	private final Target sums = new Target("Vectorius sky flow");
	private final Deque<GpuBuffer> free = new ArrayDeque<>();
	private final CloudSheet sheet = new CloudSheet();
	private final float[] data = new float[WIDTH * HEIGHT * 4];
	private final Memory[] memories = new Memory[REMEMBERED + 1];
	private int newest;
	private int buffers;
	private @Nullable Memory old;

	SkyFlow() {
		for (int i = 0; i < memories.length; i++) {
			memories[i] = new Memory();
		}
	}

	private static BindGroupLayout layout(String... names) {
		BindGroupLayout.Builder builder = BindGroupLayout.builder();
		for (String name : names) {
			builder.withUniform(name, name.equals(UNIFORMS) ? UniformType.UNIFORM_BUFFER : UniformType.COMBINED_IMAGE_SAMPLER);
		}
		return builder.build();
	}

	CloudSheet sheet() {
		return sheet;
	}

	void reset() {
		sheet.reset();
		for (Memory memory : memories) {
			memory.camera = null;
		}
	}

	/** Compares this frame with an older one. False when there is nothing to say about the clouds. */
	boolean update(CameraFrame current, CameraFrame previous, boolean valid, GpuTextureView depth, GpuTextureView color) {
		if (!valid) {
			for (Memory memory : memories) {
				memory.camera = null;
			}
		}
		long lastTime = memories[newest].time;
		newest = (newest + 1) % memories.length;
		Memory now = memories[newest];
		int width = (current.width() + 3) / 4;
		int height = (current.height() + 3) / 4;
		now.picture.ensure(GpuFormat.RG16_FLOAT, width, height);
		now.camera = current;
		now.jitter = Vectorius.upscaler().jitter();
		now.time = System.nanoTime();
		try (RenderPass pass = smallPass.begin(now.picture.view())) {
			pass.setUniform("DepthSampler", depth, VelocityRenderer.nearest());
			pass.setUniform("ColorSampler", color, VelocityRenderer.nearest());
			pass.draw(3, 1, 0, 0);
		}
		Vector3d guess = sheet.climb(current.y());
		old = choose(current, height);
		if (old == null) {
			return false;
		}

		// Only where they look: with the same point of view twice, the sky does not come closer.
		// All points along a line of sight have the same direction, so any depth will do.
		Matrix4d toDirection = moved(current, now.jitter).invert();
		Matrix4d toOld = moved(old.camera, old.jitter);
		Vector3d step = between(current, previous);
		Vector3d steps = between(current, old.camera);
		double seconds = (now.time - old.time) / 1e9;
		Vector3d drift = CloudSheet.drift(guess, step, (now.time - lastTime) / 1e9);
		Vector3d oldDrift = CloudSheet.drift(guess, steps, seconds);
		uniforms.rotate();
		try (GpuBufferSlice.MappedView view = uniforms.currentBuffer().map(false, true)) {
			Std140Builder.intoBuffer(view.data())
				.putMat4f(CloudSheet.single(toDirection))
				.putMat4f(CloudSheet.single(moved(previous, now.jitter)))
				.putMat4f(CloudSheet.single(toOld))
				.putVec4((float) drift.x, (float) drift.y, (float) drift.z, 0)
				.putVec4((float) oldDrift.x, (float) oldDrift.y, (float) oldDrift.z, 0)
				.putVec4(1F / width, 1F / height, 0, 0);
		}
		GpuBuffer target = free.poll();
		if (target == null && buffers < MAX_WAITING) {
			buffers++;
			target = RenderSystem.getDevice().createBuffer(() -> "Vectorius sky readback", GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, (long) WIDTH * HEIGHT * 16);
		}
		if (target != null) {
			sums.ensure(GpuFormat.RGBA32_FLOAT, WIDTH, HEIGHT);
			try (RenderPass pass = flowPass.begin(sums.view())) {
				bindPictures(pass);
				pass.draw(3, 1, 0, 0);
			}
			GpuBuffer waiting = target;
			CloudSheet.Frame frame = new CloudSheet.Frame(guess, steps, seconds, current.y(), toDirection, toOld, width, height);
			Readback.copy(RenderSystem.getDevice().createCommandEncoder(), sums.texture(), waiting, () -> {
				try (GpuBufferSlice.MappedView view = waiting.map(true, false)) {
					view.data().order(ByteOrder.nativeOrder()).asFloatBuffer().get(data);
				}
				free.add(waiting);
				sheet.learn(frame, data);
			});
		}
		return guess.x != 0;
	}

	/** The longer ago the better, as long as the clouds can still be found. */
	private @Nullable Memory choose(CameraFrame current, int height) {
		double unknown = sheet.isCertain() ? 0.15 / Math.abs(sheet.height()) : 1 / LOW;
		Memory best = null;
		for (int age = 1; age <= REMEMBERED; age++) {
			Memory memory = memories[(newest - age + memories.length) % memories.length];
			if (memory.camera == null || memory.camera.width() != current.width() || memory.camera.height() != current.height()) {
				break;
			}
			// One field of view or another, this is about how many pixels a radian has.
			if (best != null && between(current, memory.camera).length() * unknown * height * 0.7 > REACH) {
				break;
			}
			best = memory;
		}
		return best;
	}

	private static Matrix4d moved(CameraFrame camera, Jitter jitter) {
		return new Matrix4d().translation(2 * jitter.u(), 2 * jitter.v(), 0).mul(new Matrix4d(camera.viewProjection()));
	}

	private static Vector3d between(CameraFrame now, CameraFrame then) {
		return new Vector3d(now.x() - then.x(), now.y() - then.y(), now.z() - then.z());
	}

	private void bindPictures(RenderPass pass) {
		pass.setUniform(UNIFORMS, uniforms.currentBuffer());
		pass.setUniform("SmallSampler", memories[newest].picture.view(), VelocityRenderer.linear());
		pass.setUniform("OldSampler", old.picture.view(), VelocityRenderer.linear());
	}

	/** Leaves everything but the sky as it is. */
	void drawVelocity(GpuTextureView velocity, GpuTextureView depth) {
		try (RenderPass pass = velocityPass.begin(velocity)) {
			bindPictures(pass);
			pass.setUniform("DepthSampler", depth, VelocityRenderer.nearest());
			pass.draw(3, 1, 0, 0);
		}
	}

	@Override
	public void close() {
		uniforms.close();
		sums.close();
		for (Memory memory : memories) {
			memory.picture.close();
		}
		// Those the card still writes to are lost.
		free.forEach(GpuBuffer::close);
	}
}
