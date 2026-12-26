/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.test.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.vectorius.test.Wind;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.renderer.CloudRenderer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(CloudRenderer.class)
abstract class CloudRendererMixin {
	@WrapMethod(method = "prepare(ILnet/minecraft/client/CloudStatus;FILnet/minecraft/world/phys/Vec3;JF)V")
	private void vectorius$wind(int color, CloudStatus status, float bottomY, int range, Vec3 camera, long gameTime, float partialTicks,
		Operation<Void> original) {
		double clock = Wind.clock(gameTime + (double) partialTicks);
		original.call(color, status, bottomY, range, camera, (long) clock, (float) (clock - Math.floor(clock)));
	}
}
