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
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;

import java.util.ArrayList;
import java.util.List;

/** The columns of rain and snow the game drew this frame. */
public final class WeatherQuads {
	private record Columns(GpuBuffer vertices, GpuTextureView texture, GpuSampler sampler, int first, int count) {
	}

	private final List<Columns> drawn = new ArrayList<>();

	public void onDraw(GpuBuffer vertices, GpuTextureView texture, GpuSampler sampler, int first, int count) {
		if (count > 0) {
			drawn.add(new Columns(vertices, texture, sampler, first, count));
		}
	}

	void beginFrame() {
		drawn.clear();
	}

	boolean isEmpty() {
		return drawn.isEmpty();
	}

	void draw(RenderPass pass) {
		RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
		for (Columns columns : drawn) {
			pass.setUniform("WeatherSampler", columns.texture, columns.sampler);
			pass.setVertexBuffer(0, columns.vertices.slice());
			pass.setIndexBuffer(indices.getBuffer((columns.first + columns.count) * 6), indices.type());
			pass.drawIndexed(columns.count * 6, 1, columns.first * 6, 0, 0);
		}
	}
}
