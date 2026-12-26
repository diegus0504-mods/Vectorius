/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.iris.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.sugar.Local;
import dev.vectorius.compat.iris.PackAntiAliasing;
import dev.vectorius.compat.iris.ShaderSourcePatcher;
import net.irisshaders.iris.compat.dh.IrisDhProgram;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Optional;

/** The projection Iris makes for Distant Horizons forgets that the upscaler moved the frame. */
@Mixin(value = IrisDhProgram.class, remap = false)
abstract class IrisDhProgramMixin {
	@ModifyExpressionValue(method = "<init>", at = @At(value = "INVOKE",
		target = "Lnet/irisshaders/iris/shaderpack/programs/ProgramSource;getVertexSource()Ljava/util/Optional;"))
	private Optional<String> vectorius$move(Optional<String> source, @Local(argsOnly = true, ordinal = 1) boolean shadow) {
		return shadow || !PackAntiAliasing.isOff() ? source : source.map(ShaderSourcePatcher::withLodJitter);
	}
}
