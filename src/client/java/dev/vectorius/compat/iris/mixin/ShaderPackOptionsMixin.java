/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.iris.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.vectorius.compat.iris.ChosenOptions;
import dev.vectorius.compat.iris.PackAntiAliasing;
import net.irisshaders.iris.shaderpack.include.IncludeGraph;
import net.irisshaders.iris.shaderpack.option.OptionSet;
import net.irisshaders.iris.shaderpack.option.ShaderPackOptions;
import net.irisshaders.iris.shaderpack.option.values.MutableOptionValues;
import net.irisshaders.iris.shaderpack.option.values.OptionValues;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.HashMap;
import java.util.Map;

@Mixin(value = ShaderPackOptions.class, remap = false)
abstract class ShaderPackOptionsMixin implements ChosenOptions {
	@Shadow
	@Final
	private MutableOptionValues optionValues;

	@Unique
	private Map<String, String> vectorius$turnedOff;

	@Unique
	private Map<String, String> vectorius$before;

	@ModifyExpressionValue(method = "<init>", at = @At(value = "NEW", target = "net/irisshaders/iris/shaderpack/option/values/MutableOptionValues"))
	private MutableOptionValues vectorius$turnOff(MutableOptionValues values) {
		OptionSet options = values.getOptionSet();
		vectorius$turnedOff = PackAntiAliasing.toTurnOff(options);
		vectorius$before = new HashMap<>();
		vectorius$turnedOff.keySet().forEach(name -> vectorius$before.put(name, options.isBooleanOption(name)
			? Boolean.toString(values.getBooleanValueOrDefault(name)) : values.getStringValueOrDefault(name)));
		values.addAll(vectorius$turnedOff);
		return values;
	}

	@ModifyExpressionValue(method = "<init>", at = @At(value = "INVOKE",
		target = "Lnet/irisshaders/iris/shaderpack/include/IncludeGraph;map(Ljava/util/function/Function;)Lnet/irisshaders/iris/shaderpack/include/IncludeGraph;"))
	private IncludeGraph vectorius$keepNoiseChanging(IncludeGraph graph) {
		return PackAntiAliasing.keepNoiseChanging(graph);
	}

	@Override
	public OptionValues vectorius$chosen() {
		return PackAntiAliasing.chosen(optionValues, vectorius$turnedOff, vectorius$before);
	}
}
