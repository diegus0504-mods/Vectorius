/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.iris.mixin;

import com.mojang.renderpearl.api.textures.GpuTexture;
import net.irisshaders.iris.compat.dh.DHCompatInternal;
import net.irisshaders.iris.compat.dh.IrisDhProgram;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * When the level gets another depth texture, Iris gives it to every program, those of Distant Horizons too. They only
 * get their own back when the size changed as well, and until then distant terrain is drawn over what is near. The
 * upscaler does just that when what it draws is as big as what was drawn before.
 */
@Mixin(value = DHCompatInternal.class, remap = false)
abstract class DHCompatInternalMixin {
	@Shadow
	private List<IrisDhProgram> programs;
	@Shadow
	private IrisDhProgram shadow;
	@Shadow
	private IrisDhProgram genericShadow;
	@Shadow
	private GpuTexture depth;

	@Inject(method = "setup", at = @At("RETURN"))
	private void vectorius$ownDepth(CallbackInfo ci) {
		if (depth == null) {
			return;
		}
		for (IrisDhProgram program : programs) {
			if (program != shadow && program != genericShadow && program.getFramebuffer().getDepthView().texture() != depth) {
				program.getFramebuffer().addDepthAttachment(depth);
			}
		}
	}
}
