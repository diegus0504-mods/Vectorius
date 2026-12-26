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
import dev.vectorius.motion.EntityIdentity;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderDispatcher.class)
abstract class EntityRenderDispatcherMixin {
	@Inject(method = "extractEntity", at = @At("RETURN"))
	private void vectorius$identify(Entity entity, float partialTicks, CallbackInfoReturnable<EntityRenderState> cir) {
		((EntityIdentity) cir.getReturnValue()).vectorius$setOwner(entity.getId());
	}

	@Inject(method = "submit", at = @At("HEAD"))
	private void vectorius$begin(CallbackInfo ci, @Local(argsOnly = true) EntityRenderState state) {
		Vectorius.motion().beginOwner(((EntityIdentity) state).vectorius$owner());
	}

	@Inject(method = "submit", at = @At("RETURN"))
	private void vectorius$end(CallbackInfo ci) {
		Vectorius.motion().endOwner();
	}
}
