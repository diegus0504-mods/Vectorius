/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.mixin.motion;

import com.llamalad7.mixinextras.sugar.Local;
import dev.vectorius.Vectorius;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(BlockEntityRenderDispatcher.class)
abstract class BlockEntityRenderDispatcherMixin {
	@Inject(method = "submit", at = @At("HEAD"))
	private void vectorius$begin(CallbackInfo ci, @Local(argsOnly = true) BlockEntityRenderState state) {
		Vectorius.motion().beginOwner(state.blockPos);
	}

	@Inject(method = "submit", at = @At("RETURN"))
	private void vectorius$end(CallbackInfo ci) {
		Vectorius.motion().endOwner();
	}
}
