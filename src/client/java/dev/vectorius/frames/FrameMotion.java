/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.frames;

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
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.vectorius.compat.FullscreenPass;
import dev.vectorius.core.CameraFrame;
import dev.vectorius.render.Target;
import dev.vectorius.render.VelocityRenderer;
import dev.vectorius.upscale.Jitter;
import net.minecraft.client.renderer.MappableRingBuffer;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/** How everything on the screen moved, with its size and with the hand: what any {@link Generator} starts from. */
final class FrameMotion implements AutoCloseable {
	static final String UNIFORMS = "VectoriusMiddle";
	/** What the camera sees from, in blocks. */
	static final float NEAR = 0.05F;
	private static final float LONGEST = 200;
	/** In blocks. Farther from where it counts from, a position would not be exact enough. */
	private static final double FARTHEST = 1024;
	private static final BindGroupLayout MOTION = BindGroupLayout.builder().withUniform("MotionSampler", UniformType.COMBINED_IMAGE_SAMPLER).build();

	private final FullscreenPass motionPass = new FullscreenPass("frame_motion", GpuFormat.RGBA16_FLOAT, false, layout("DepthSampler", "VelocitySampler"));
	private final FullscreenPass handPass = new FullscreenPass("frame_hand", GpuFormat.RGBA16_FLOAT, false, MOTION);
	private final FullscreenPass velocityPass = new FullscreenPass("frame_velocity", GpuFormat.RG16_FLOAT, false, MOTION);
	private final FullscreenPass depthPass = new FullscreenPass("frame_depth", GpuFormat.R32_FLOAT, false, layout("MotionSampler"));
	private final MappableRingBuffer uniforms = new MappableRingBuffer(() -> "Vectorius middle", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE,
		new Std140SizeCalculator().putMat4f().putMat4f().putVec4().putVec4().putVec4().get());

	private Target motion = new Target("Vectorius frame motion");
	private Target previousMotion = new Target("Vectorius previous frame motion");
	private Target withHand = new Target("Vectorius frame motion with the hand");
	private final Target velocity = new Target("Vectorius frame velocity");
	private final Target depth = new Target("Vectorius frame depth");
	private boolean handDrawn;
	private @Nullable CameraFrame camera;
	private final Matrix4f toPrevious = new Matrix4f();
	private double originX;
	private double originY;
	private double originZ;
	private float far;
	/** From the depth of the level to one that reaches as far as {@link #far}. */
	private float depthScale = 1;
	private float depthOffset;
	private long lastTime;
	private float milliseconds;
	/** Whether there is a whole frame before this one, and this one has begun. */
	private boolean continues;
	private boolean begun;
	private boolean hasPrevious;

	static BindGroupLayout layout(String... samplers) {
		BindGroupLayout.Builder builder = BindGroupLayout.builder().withUniform(UNIFORMS, UniformType.UNIFORM_BUFFER);
		for (String sampler : samplers) {
			builder.withUniform(sampler, UniformType.COMBINED_IMAGE_SAMPLER);
		}
		return builder.build();
	}

	static GpuSampler nearest() {
		return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
	}

	/**
	 * Once the level is drawn, while its depth is still there.
	 *
	 * @param withEdges whether what is around the edge of something moves with it, or whoever uses it sees to that
	 */
	void begin(VelocityRenderer vectors, int width, int height, Jitter jitter, float far, boolean withEdges) {
		GpuTextureView depth = vectors.frameDepth();
		GpuTextureView velocity = vectors.velocityView();
		if (depth == null || velocity == null) {
			reset();
			return;
		}
		Target oldest = previousMotion;
		previousMotion = motion;
		motion = oldest;
		boolean resized = previousMotion.ensure(GpuFormat.RGBA16_FLOAT, width, height);
		motion.ensure(GpuFormat.RGBA16_FLOAT, width, height);
		continues = hasPrevious && !resized && vectors.isHistoryValid();
		begun = true;
		handDrawn = false;
		camera = vectors.camera();
		this.far = vectors.farthest(far);
		depthScale = 1;
		depthOffset = 0;
		if (this.far != far) {
			// The terrain of Distant Horizons goes on behind the far plane of the level, where its depth is less than nothing.
			Matrix4f level = levelProjection();
			float scale = NEAR / (this.far - NEAR);
			depthScale = scale * this.far / level.m32();
			depthOffset = scale * (this.far * level.m22() / level.m32() - 1);
		}
		if (Math.abs(camera.x() - originX) > FARTHEST || Math.abs(camera.y() - originY) > FARTHEST || Math.abs(camera.z() - originZ) > FARTHEST) {
			originX = camera.x();
			originY = camera.y();
			originZ = camera.z();
			continues = false;
		}
		long now = System.nanoTime();
		milliseconds = Math.clamp((now - lastTime) / 1e6F, 0.1F, LONGEST);
		lastTime = now;

		toPrevious.set(vectors.currentToPrevious());
		uniforms.rotate();
		GpuBuffer buffer = uniforms.currentBuffer();
		try (GpuBufferSlice.MappedView view = buffer.map(false, true)) {
			Std140Builder.intoBuffer(view.data())
				.putMat4f(toPrevious)
				.putMat4f(levelToCurrent())
				.putVec4(velocity.getWidth(0), velocity.getHeight(0), width, height)
				.putVec4(jitter.x(), jitter.y(), RenderSystem.getDevice().getDeviceInfo().isZZeroToOne() ? 1 : 0, withEdges ? 1 : 0)
				.putVec4(depthScale, depthOffset, 0.5F, 0);
		}
		GpuSampler nearest = nearest();
		try (RenderPass pass = motionPass.begin(motion.view())) {
			pass.setUniform(UNIFORMS, buffer);
			pass.setUniform("DepthSampler", depth, nearest);
			pass.setUniform("VelocitySampler", velocity, nearest);
			pass.draw(3, 1, 0, 0);
		}
	}

	/** For the hand, which may be drawn after the level; null when nobody needs it. */
	@Nullable Target forHand() {
		return begun ? motion : null;
	}

	/** Something was drawn there. */
	void handDrawn() {
		handDrawn = true;
	}

	/** Once everything but the interface is drawn. @return false if the level was not */
	boolean finish() {
		if (!begun) {
			reset();
			return false;
		}
		begun = false;
		if (handDrawn) {
			fill(handPass, GpuFormat.RGBA16_FLOAT, withHand);
			Target without = motion;
			motion = withHand;
			withHand = without;
		}
		hasPrevious = true;
		return true;
	}

	private Target fill(FullscreenPass how, GpuFormat format, Target to) {
		to.ensure(format, motion.view().getWidth(0), motion.view().getHeight(0));
		try (RenderPass pass = how.begin(to.view())) {
			if (how == depthPass) {
				pass.setUniform(UNIFORMS, uniforms.currentBuffer());
			}
			pass.setUniform("MotionSampler", motion.view(), nearest());
			pass.draw(3, 1, 0, 0);
		}
		return to;
	}

	/** Those of {@link #current} on their own, as the makers of cards want them. */
	Target velocity() {
		return fill(velocityPass, GpuFormat.RG16_FLOAT, velocity);
	}

	/** That of {@link #current} on its own, from 1 near the camera to 0 as far as {@link #far}. */
	Target depth() {
		return fill(depthPass, GpuFormat.R32_FLOAT, depth);
	}

	/** rg: previousUv - currentUv, b: depth, a: 1 where only the camera moved. */
	Target current() {
		return motion;
	}

	Target previous() {
		return previousMotion;
	}

	GpuBuffer uniforms() {
		return uniforms.currentBuffer();
	}

	/** Whether the frame before has anything to do with this one. */
	boolean continues() {
		return continues;
	}

	/** From where something is on the screen to where it was. */
	Matrix4f toPrevious() {
		return farther().mul(toPrevious).mul(farther().invert());
	}

	Matrix4f toCurrent() {
		return farther().mul(levelToCurrent()).mul(farther().invert());
	}

	private Matrix4f levelToCurrent() {
		return new Matrix4f(new Matrix4d(toPrevious).invert());
	}

	private Matrix4f farther() {
		return new Matrix4f().m22(depthScale).m32(depthOffset);
	}

	/** Which way the camera looks. */
	Matrix4f view() {
		Vector3f right = right();
		Vector3f up = up();
		Vector3f forward = forward();
		return new Matrix4f(
			right.x, up.x, -forward.x, 0,
			right.y, up.y, -forward.y, 0,
			right.z, up.z, -forward.z, 0,
			0, 0, 0, 1);
	}

	/** Everything between {@link #view} and the screen, without what the upscaler moved it by. */
	Matrix4f projection() {
		return farther().mul(levelProjection());
	}

	private Matrix4f levelProjection() {
		return new Matrix4f(camera.viewProjection()).mul(view().invert());
	}

	/** Of the camera, in the world, from a place that hardly ever changes. */
	Vector3f position() {
		return new Vector3f((float) (camera.x() - originX), (float) (camera.y() - originY), (float) (camera.z() - originZ));
	}

	/** Where the right of the screen is in the world. */
	Vector3f right() {
		Matrix4fc view = camera.viewProjection();
		return new Vector3f(view.m00(), view.m10(), view.m20()).normalize();
	}

	Vector3f up() {
		return scaledUp().normalize();
	}

	private Vector3f scaledUp() {
		Matrix4fc view = camera.viewProjection();
		return new Vector3f(view.m01(), view.m11(), view.m21());
	}

	Vector3f forward() {
		Matrix4fc view = camera.viewProjection();
		return new Vector3f(view.m03(), view.m13(), view.m23()).normalize();
	}

	/** In radians. */
	float verticalFov() {
		return (float) (2 * Math.atan(1 / scaledUp().length()));
	}

	/** What the camera sees until, in blocks. */
	float far() {
		return far;
	}

	/** Since the frame before. */
	float milliseconds() {
		return milliseconds;
	}

	/** What comes next has nothing to do with what came before. */
	void reset() {
		hasPrevious = false;
		begun = false;
	}

	@Override
	public void close() {
		reset();
		motion.close();
		previousMotion.close();
		withHand.close();
		velocity.close();
		depth.close();
		uniforms.close();
	}
}
