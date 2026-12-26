/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.iris.mixin;

import dev.vectorius.compat.dh.LodProjection;
import net.irisshaders.iris.uniforms.MatrixUniforms;
import org.joml.Matrix4fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.function.Supplier;

@Mixin(value = MatrixUniforms.class, remap = false)
abstract class MatrixUniformsMixin {
	@ModifyVariable(method = "addDHMatrix", at = @At("HEAD"), argsOnly = true)
	private static Supplier<Matrix4fc> vectorius$rememberProjection(Supplier<Matrix4fc> projection) {
		return () -> LodProjection.remember(projection.get());
	}
}
