/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.iris.mixin;

import dev.vectorius.Vectorius;
import net.irisshaders.iris.pathways.HandRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** Iris draws the hand itself, squeezed in depth and with view bobbing in the projection. */
@Mixin(value = HandRenderer.class, remap = false)
abstract class HandRendererMixin {
	@ModifyArg(method = "setupGlState", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"))
	private Matrix4f vectorius$captureProjection(Matrix4f projection) {
		// The model view matrix is the identity here.
		Vectorius.renderer().captureHand(projection);
		Vectorius.upscaler().moveHand(projection);
		return projection;
	}
}
