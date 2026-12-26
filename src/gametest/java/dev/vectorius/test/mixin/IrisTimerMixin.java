/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.test.mixin;

import dev.vectorius.test.ShaderClock;
import net.irisshaders.iris.uniforms.SystemTimeUniforms;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = SystemTimeUniforms.Timer.class, remap = false)
abstract class IrisTimerMixin {
	@ModifyVariable(method = "beginFrame", at = @At("STORE"), ordinal = 2)
	private long vectorius$hurry(long milliseconds) {
		return milliseconds * ShaderClock.strength;
	}
}
