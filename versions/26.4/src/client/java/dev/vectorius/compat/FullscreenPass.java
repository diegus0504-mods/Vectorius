/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.resources.Identifier;

import java.util.Optional;

/** 26.4: the target format belongs to an explicit pass layout, as Vulkan wants it. */
public final class FullscreenPass {
	private final String name;
	private final RenderPassLayout passLayout;
	private final RenderPipeline pipeline;

	public FullscreenPass(String name, GpuFormat format, boolean blend, BindGroupLayout layout, GpuFormat... extra) {
		this.name = name;
		this.passLayout = RenderPassLayout.simple("Vectorius " + name, format, extra);
		RenderPipeline.Builder builder = RenderPipeline.builder()
			.withLocation(Identifier.fromNamespaceAndPath("vectorius", "pipeline/" + name))
			.withVertexShader(Identifier.fromNamespaceAndPath("vectorius", "core/fullscreen"))
			.withFragmentShader(Identifier.fromNamespaceAndPath("vectorius", "core/" + name))
			.withBindGroupLayout(layout)
			.withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
			.withColorTargetState(0, new ColorTargetState(blend ? Optional.of(BlendFunction.TRANSLUCENT) : Optional.empty(),
				ColorTargetState.WRITE_ALL));
		for (int i = 0; i < extra.length; i++) {
			builder.withColorTargetState(i + 1, new ColorTargetState(Optional.empty(), ColorTargetState.WRITE_ALL));
		}
		this.pipeline = builder.build();
	}

	private FullscreenPass(String name, BindGroupLayout layout) {
		this.name = name;
		this.passLayout = RenderPassLayouts.DEPTH_ONLY;
		this.pipeline = RenderPipeline.builder()
			.withLocation(Identifier.fromNamespaceAndPath("vectorius", "pipeline/" + name))
			.withVertexShader(Identifier.fromNamespaceAndPath("vectorius", "core/fullscreen"))
			.withFragmentShader(Identifier.fromNamespaceAndPath("vectorius", "core/" + name))
			.withBindGroupLayout(layout)
			.withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
			.withDepthStencilState(new DepthStencilState(CompareOp.ALWAYS_PASS, true))
			.build();
	}

	/** Writes depth and nothing else. */
	public static FullscreenPass depth(String name, BindGroupLayout layout) {
		return new FullscreenPass(name, layout);
	}

	public RenderPass beginDepth(GpuTextureView target) {
		return begin(target);
	}

	public RenderPass begin(GpuTextureView target, GpuTextureView... extra) {
		RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
			.createRenderPass(() -> "Vectorius " + name, passLayout, target, extra);
		pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline, pass.activeSubpass()));
		return pass;
	}
}
