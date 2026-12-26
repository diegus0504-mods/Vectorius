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
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import dev.vectorius.Vectorius;
import dev.vectorius.compat.iris.IrisDepth;
import dev.vectorius.upscale.Jitter;
import net.minecraft.client.renderer.MappableRingBuffer;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

final class FrameUniforms implements AutoCloseable {
	static final String NAME = "VectoriusFrame";
	/** Covers rounding only. More would let what is just under the ground show through. */
	private static final float EXACT_MARGIN = 5e-4F;
	/** Complementary, for one, moves chickens and slimes by up to this much. */
	private static final float SHADER_PACK_MARGIN = 6e-3F;
	private static final int SIZE = new Std140SizeCalculator().putMat4f().putMat4f().putMat4f().putVec4().putVec4().putVec4().get();

	/** Rain and snow are known exactly. */
	static final float WEATHER_EXACT = 0;
	/** Nobody knows where the shader pack drew them. */
	static final float WEATHER_ANYWHERE = 1;
	/** It is known where, but not how much they show. */
	static final float WEATHER_WHERE = 2;
	/** Same, and what falls also makes ripples and splashes on the ground that nobody knows about. */
	static final float WEATHER_WHERE_FALLING = 3;

	private final MappableRingBuffer buffer =
		new MappableRingBuffer(() -> "Vectorius frame", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE, SIZE);

	/**
	 * While upscaling, every frame is drawn a fraction of a pixel away from the last one. Both cameras are moved
	 * as much as this frame was: that puts everything where it was drawn, and keeps the difference out of the vectors.
	 */
	GpuBuffer upload(Matrix4fc currentToPreviousClip, Matrix4fc current, Matrix4fc previous, boolean valid, int width, int height, float weatherMode, Matrix4fc projection) {
		return upload(currentToPreviousClip, current, previous, valid, width, height, weatherMode, projection, Vectorius.upscaler().jitter(), Vectorius.upscaler().previousJitter());
	}

	/** For what is drawn after the upscaler, which is not moved. */
	GpuBuffer upload(Matrix4fc currentToPreviousClip, Matrix4fc current, Matrix4fc previous, boolean valid, int width, int height, float weatherMode, Matrix4fc projection,
		Jitter jitter, Jitter before) {
		Matrix4f toView = new Matrix4f(projection).invert();
		buffer.rotate();
		GpuBuffer target = buffer.currentBuffer();
		boolean zeroToOne = RenderSystem.getDevice().getDeviceInfo().isZZeroToOne();
		try (GpuBufferSlice.MappedView view = target.map(false, true)) {
			Std140Builder.intoBuffer(view.data())
				.putMat4f(jitter.unapply(jitter.apply(currentToPreviousClip, new Matrix4f()), new Matrix4f()))
				.putMat4f(jitter.apply(current, new Matrix4f()))
				.putMat4f(jitter.apply(previous, new Matrix4f()))
				.putVec4(zeroToOne ? 1 : 0, valid ? 1 : 0, width, height)
				.putVec4(IrisDepth.current() != null ? SHADER_PACK_MARGIN : EXACT_MARGIN, weatherMode, toView.m23(), toView.m33())
				.putVec4(before.u() - jitter.u(), before.v() - jitter.v(), 0, 0);
		}
		return target;
	}

	GpuBuffer current() {
		return buffer.currentBuffer();
	}

	@Override
	public void close() {
		buffer.close();
	}
}
