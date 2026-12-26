/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.test.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.vectorius.Vectorius;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The waits of other mods are at the same place as ours. This is after all of them, whoever goes first. */
@Mixin(RenderSystem.class)
abstract class PollTimeMixin {
	@Inject(method = "pollEvents", at = @At("HEAD"))
	private static void vectorius$readingTheMouse(CallbackInfo ci) {
		if (Vectorius.latency() != null) {
			((LowLatencyAccessor) (Object) Vectorius.latency()).vectorius$setBegun(System.nanoTime());
		}
	}
}
