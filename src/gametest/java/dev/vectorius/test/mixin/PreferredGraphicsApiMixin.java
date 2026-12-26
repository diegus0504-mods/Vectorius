/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.test.mixin;

import com.mojang.renderpearl.api.device.GpuBackend;
import net.minecraft.client.PreferredGraphicsApi;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The test harness ignores options.txt, so the backend under test is chosen here. */
@Mixin(PreferredGraphicsApi.class)
abstract class PreferredGraphicsApiMixin {
	@Shadow
	public abstract GpuBackend[] getBackendsToTry();

	@Inject(method = "getBackendsToTry", at = @At("HEAD"), cancellable = true)
	private void vectorius$forceBackend(CallbackInfoReturnable<GpuBackend[]> cir) {
		String wanted = System.getProperty("vectorius.test.backend");
		if (wanted != null) {
			PreferredGraphicsApi api = PreferredGraphicsApi.valueOf(wanted.toUpperCase(java.util.Locale.ROOT));
			if ((Object) this != api) {
				cir.setReturnValue(api.getBackendsToTry());
			}
		}
	}
}
