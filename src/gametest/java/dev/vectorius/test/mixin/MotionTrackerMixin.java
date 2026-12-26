/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.test.mixin;

import dev.vectorius.motion.MotionTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.nio.ByteBuffer;

/** Negative control: every object claims to have been 5 cm to the side. Vectors and expected depth agree, and are wrong. */
@Mixin(value = MotionTracker.class, remap = false)
abstract class MotionTrackerMixin {
	@Unique
	private static final boolean SHIFTED = Boolean.getBoolean("vectorius.test.shifted");

	@Inject(method = "writeMoved", at = @At("RETURN"))
	private void vectorius$shift(ByteBuffer target, float dx, float dy, float dz, CallbackInfoReturnable<Integer> cir) {
		if (SHIFTED) {
			int end = target.limit() / 2 + target.position();
			for (int at = end - cir.getReturnValue() * 12; at < end; at += 12) {
				target.putFloat(at, target.getFloat(at) + 0.05F);
			}
		}
	}
}
