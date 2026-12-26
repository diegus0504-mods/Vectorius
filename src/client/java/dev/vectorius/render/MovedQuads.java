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
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import dev.vectorius.compat.MovedQuadsPass;
import dev.vectorius.core.CameraFrame;
import dev.vectorius.motion.MotionTracker;
import net.minecraft.client.renderer.MappableRingBuffer;
import org.jspecify.annotations.Nullable;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** The quads of everything that moved this frame, on the GPU. */
final class MovedQuads {
	private @Nullable MappableRingBuffer buffer;
	private int streamSize;
	private int vertices;
	private int newVertices;
	private int changedVertices;

	/** Without cameras everything is drawn, moved or not. */
	void upload(MotionTracker motion, @Nullable CameraFrame now, @Nullable CameraFrame before) {
		vertices = 0;
		newVertices = 0;
		changedVertices = 0;
		int needed = motion.capacity() * MovedQuadsPass.VERTEX_SIZE;
		if (needed == 0) {
			return;
		}
		if (buffer == null || buffer.size() < needed) {
			close();
			buffer = new MappableRingBuffer(() -> "Vectorius moved quads", GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_MAP_WRITE,
				Math.max(1 << 18, Integer.highestOneBit(needed) * 2));
		}
		streamSize = needed / 2;
		buffer.rotate();
		try (GpuBufferSlice.MappedView view = buffer.currentBuffer().map(0, needed, false, true)) {
			ByteBuffer data = view.data().order(ByteOrder.nativeOrder());
			vertices = now == null ? motion.writeAll(data) : motion.writeMoved(data,
				(float) (now.x() - before.x()), (float) (now.y() - before.y()), (float) (now.z() - before.z()));
			newVertices = motion.writeNew(data);
			changedVertices = motion.writeChanged(data);
		}
	}

	void close() {
		if (buffer != null) {
			buffer.close();
			buffer = null;
		}
	}

	boolean isEmpty() {
		return vertices == 0;
	}

	boolean hasNew() {
		return newVertices != 0;
	}

	void draw(RenderPass pass) {
		draw(pass, 0, vertices, true);
	}

	void drawNew(RenderPass pass) {
		draw(pass, vertices, newVertices, false);
	}

	/** Whatever may look different from the last frame for reasons no vector can tell. */
	boolean hasUnexplained() {
		return newVertices + changedVertices != 0;
	}

	void drawUnexplained(RenderPass pass) {
		draw(pass, vertices, newVertices + changedVertices, false);
	}

	private void draw(RenderPass pass, int first, int count, boolean moving) {
		int indices = count / 4 * 6;
		RenderSystem.AutoStorageIndexBuffer quads = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
		GpuBuffer data = buffer.currentBuffer();
		pass.setVertexBuffer(0, data.slice(0, streamSize));
		pass.setVertexBuffer(1, data.slice(moving ? streamSize : 0, streamSize));
		pass.setIndexBuffer(quads.getBuffer(indices), quads.type());
		pass.drawIndexed(indices, 1, 0, first, 0);
	}
}
