/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/** Clouds are one stiff piece that drifts west. The game builds them on the GPU, so the same buffers are drawn again. */
public final class CloudMotion {
	private static final double BLOCKS_PER_TICK = 0.030000001F;
	/** The wind crosses one cell in this time. More in a single frame is a clock being set. */
	private static final double MAX_TICKS = 400;

	private @Nullable GpuBuffer info;
	private @Nullable GpuBuffer faces;
	private int quads;

	private long ticks;
	private float partialTicks;
	private float height;
	private Vec3 camera = Vec3.ZERO;

	private boolean hasPast;
	private long previousTicks;
	private float previousPartialTicks;
	private float previousHeight;
	private Vec3 previousCamera = Vec3.ZERO;

	void beginFrame() {
		hasPast = info != null;
		previousTicks = ticks;
		previousPartialTicks = partialTicks;
		previousHeight = height;
		previousCamera = camera;
		info = null;
	}

	public void onPrepare(float height, Vec3 camera, long ticks, float partialTicks) {
		this.height = height;
		this.camera = camera;
		this.ticks = ticks;
		this.partialTicks = partialTicks;
	}

	public void onDraw(GpuBuffer info, GpuBuffer faces, int quads) {
		this.info = info;
		this.faces = faces;
		this.quads = quads;
	}

	boolean drawn() {
		return info != null;
	}

	/** From where a piece of cloud is, relative to this camera, to where it was, relative to the last one. */
	@Nullable Vector3f toPrevious() {
		double passed = ticks - previousTicks + (double) (partialTicks - previousPartialTicks);
		if (info == null || !hasPast || Math.abs(passed) > MAX_TICKS) {
			return null;
		}
		return new Vector3f((float) (camera.x - previousCamera.x + passed * BLOCKS_PER_TICK),
			(float) (camera.y - previousCamera.y + previousHeight - height), (float) (camera.z - previousCamera.z));
	}

	void draw(RenderPass pass) {
		RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
		pass.setUniform("CloudInfo", info);
		pass.setUniform("CloudFaces", faces);
		pass.setVertexBuffer(0, null);
		pass.setIndexBuffer(indices.getBuffer(quads * 6), indices.type());
		pass.drawIndexed(quads * 6, 1, 0, 0, 0);
	}
}
