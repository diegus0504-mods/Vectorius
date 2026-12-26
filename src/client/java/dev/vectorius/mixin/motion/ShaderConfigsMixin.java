/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.mixin.motion;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import dev.vectorius.core.PackClouds;
import net.minecraft.client.renderer.ShaderManager;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Makes a program out of whatever core/clouds.vsh is loaded. */
@Mixin(ShaderManager.Configs.class)
abstract class ShaderConfigsMixin {
	@Unique
	private static final Identifier PACK_CLOUDS = Identifier.fromNamespaceAndPath("vectorius", "core/pack_clouds");
	@Unique
	private static final Identifier CLOUDS = Identifier.fromNamespaceAndPath("vectorius", "core/clouds");

	@Shadow
	public abstract String getShader(Identifier id, ShaderType type);

	@ModifyReturnValue(method = "getShader", at = @At("RETURN"))
	private @Nullable String vectorius$packClouds(@Nullable String source, @Local(argsOnly = true) Identifier id, @Local(argsOnly = true) ShaderType type) {
		if (!id.equals(PACK_CLOUDS)) {
			return source;
		}
		String adapted = PackClouds.adapt(getShader(Identifier.withDefaultNamespace("core/clouds"), type));
		return adapted != null ? adapted : getShader(CLOUDS, type);
	}
}
