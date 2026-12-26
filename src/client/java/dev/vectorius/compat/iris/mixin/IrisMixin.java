/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.iris.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.vectorius.compat.iris.ChosenOptions;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.shaderpack.option.ShaderPackOptions;
import net.irisshaders.iris.shaderpack.option.values.OptionValues;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = Iris.class, remap = false)
abstract class IrisMixin {
	@WrapOperation(method = "saveShaderPackConfig(Lnet/irisshaders/iris/shaderpack/ShaderPack;Ljava/nio/file/Path;)V", at = @At(value = "INVOKE",
		target = "Lnet/irisshaders/iris/shaderpack/option/ShaderPackOptions;getOptionValues()Lnet/irisshaders/iris/shaderpack/option/values/OptionValues;"))
	private static OptionValues vectorius$saveWhatWasChosen(ShaderPackOptions options, Operation<OptionValues> original) {
		return ((ChosenOptions) options).vectorius$chosen();
	}
}
