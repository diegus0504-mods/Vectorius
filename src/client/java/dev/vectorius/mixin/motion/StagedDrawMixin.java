/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.mixin.motion;

import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import dev.vectorius.motion.DrawAccess;
import net.minecraft.client.renderer.StagedVertexBuffer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import java.nio.ByteBuffer;
import java.util.List;

@Mixin(StagedVertexBuffer.Draw.class)
abstract class StagedDrawMixin implements DrawAccess {
	@Shadow
	@Final
	private PrimitiveTopology primitiveTopology;

	@Shadow
	@Final
	private List<ByteBufferBuilder.Result> vertexBufferSlices;

	@Shadow
	private int vertexBufferSize;

	@Shadow
	private int vertexCount;

	@Override
	public int vectorius$vertexCount() {
		return vertexCount;
	}

	@Override
	public int vectorius$byteSize() {
		return vertexBufferSize;
	}

	@Override
	public PrimitiveTopology vectorius$topology() {
		return primitiveTopology;
	}

	@Override
	public ByteBuffer vectorius$slice(int index) {
		return vertexBufferSlices.get(index).byteBuffer();
	}
}
