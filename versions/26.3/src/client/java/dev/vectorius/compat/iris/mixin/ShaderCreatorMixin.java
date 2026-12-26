/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.iris.mixin;

import com.google.common.collect.ImmutableSet;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import dev.vectorius.compat.iris.ShaderMotion;
import net.irisshaders.iris.gl.blending.AlphaTest;
import net.irisshaders.iris.gl.state.FogMode;
import net.irisshaders.iris.gl.state.ShaderAttributeInputs;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.pipeline.WorldRenderingPipeline;
import net.irisshaders.iris.pipeline.programs.ShaderCreator;
import net.irisshaders.iris.pipeline.programs.ShaderKey;
import net.irisshaders.iris.pipeline.programs.ShaderSupplier;
import net.irisshaders.iris.pipeline.transform.Patch;
import net.irisshaders.iris.shaderpack.loading.ProgramId;
import net.irisshaders.iris.shaderpack.programs.ProgramSource;
import net.irisshaders.iris.uniforms.FrameUpdateNotifier;
import net.irisshaders.iris.uniforms.custom.CustomUniforms;
import org.spongepowered.asm.mixin.Mixin;

import java.util.function.Supplier;

/** Last moment a program is still what its author wrote. Only the package of VertexFormat changes between versions. */
@Mixin(value = ShaderCreator.class, remap = false)
abstract class ShaderCreatorMixin {
	@WrapMethod(method = "create")
	private static ShaderSupplier vectorius$followMotion(WorldRenderingPipeline pipeline, String name, ShaderKey key, ProgramSource source,
		ProgramId programId, AlphaTest fallbackAlpha, VertexFormat vertexFormat, ShaderAttributeInputs inputs,
		FrameUpdateNotifier updateNotifier, IrisRenderingPipeline parent, Supplier<ImmutableSet<Integer>> flipped, FogMode fogMode,
		boolean isIntensity, boolean isFullbright, boolean isShadowPass, boolean isLines, CustomUniforms customUniforms,
		Patch patch, Operation<ShaderSupplier> original) {
		if (isShadowPass) {
			return original.call(pipeline, name, key, source, programId, fallbackAlpha, vertexFormat, inputs, updateNotifier, parent, flipped,
				fogMode, isIntensity, isFullbright, isShadowPass, isLines, customUniforms, patch);
		}
		return ShaderMotion.Lookup.create(parent, key, source, program -> original.call(pipeline, name, key, program, programId, fallbackAlpha,
			vertexFormat, inputs, updateNotifier, parent, flipped, fogMode, isIntensity, isFullbright, isShadowPass, isLines, customUniforms, patch));
	}
}
