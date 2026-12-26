/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.mixin.motion;

import dev.vectorius.Vectorius;
import dev.vectorius.motion.MotionTracker;
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Iris calls this twice per frame, for the solid and the translucent hand; both add to the same frame. */
@Mixin(FirstPersonHandsAndItemsRenderer.class)
abstract class FirstPersonHandsMixin {
	@Unique
	private static final Object HANDS = "hands";

	@Inject(method = "submitHandsWithItems", at = @At("HEAD"))
	private void vectorius$begin(CallbackInfo ci) {
		MotionTracker motion = Vectorius.handMotion();
		motion.start();
		motion.beginOwner(HANDS);
	}

	@Inject(method = "submitHandsWithItems", at = @At("RETURN"))
	private void vectorius$end(CallbackInfo ci) {
		Vectorius.handMotion().endOwner();
	}
}
