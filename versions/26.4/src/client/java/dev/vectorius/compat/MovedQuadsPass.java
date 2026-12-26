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
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import dev.vectorius.compat.iris.IrisDepth;
import dev.vectorius.core.PackClouds;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.Optional;
import java.util.OptionalDouble;

/** Draws quads of the level again: moved ones, which carry where each vertex is and was, the clouds, or rain and snow. */
public final class MovedQuadsPass {
	public static final int VERTEX_SIZE = 24;
	private static final VertexFormat FORMAT = VertexFormat.builder(0)
		.addAttribute("Position", GpuFormat.RGB32_FLOAT)
		.build();
	private static final VertexFormat PREVIOUS = VertexFormat.builder(0)
		.addAttribute("Previous", GpuFormat.RGB32_FLOAT)
		.build();

	private final String name;
	private final RenderPassLayout passLayout;
	private final RenderPipeline pipeline;
	/** With the program of the resource packs, while no shader pack draws the clouds. */
	private final @Nullable RenderPipeline packPipeline;

	public MovedQuadsPass(String name, GpuFormat format, BindGroupLayout layout) {
		this(name, "moved", null, FORMAT, format, layout);
	}

	/** Uses the buffers of the game itself, which hold no vertices but the faces of each cloud cell. */
	public static MovedQuadsPass clouds(String name, GpuFormat format, BindGroupLayout layout) {
		return new MovedQuadsPass(name, "clouds", "pack_clouds", null, format, layout, BindGroupLayouts.CLOUD_INFO, BindGroupLayouts.FOG);
	}

	/** Uses the vertices of the game itself. */
	public static MovedQuadsPass weather(String name, GpuFormat format, BindGroupLayout layout) {
		return new MovedQuadsPass(name, "weather", null, DefaultVertexFormat.PARTICLE, format, layout);
	}

	/** One point for every vertex, which finds out by itself where it goes. */
	public static MovedQuadsPass points(String name, String vertexShader, GpuFormat format, BindGroupLayout layout) {
		return new MovedQuadsPass(name, vertexShader, null, null, format, layout);
	}

	private MovedQuadsPass(String name, String vertexShader, @Nullable String packVertexShader, @Nullable VertexFormat vertices, GpuFormat format, BindGroupLayout... layouts) {
		this.name = name;
		this.passLayout = RenderPassLayout.simple("Vectorius " + name, format, GpuFormat.D32_FLOAT);
		this.pipeline = build(name, vertexShader, vertices, format, layouts);
		this.packPipeline = packVertexShader == null ? null : build(name, packVertexShader, vertices, format, layouts);
	}

	private static RenderPipeline build(String name, String vertexShader, @Nullable VertexFormat vertices, GpuFormat format, BindGroupLayout... layouts) {
		RenderPipeline.Builder builder = RenderPipeline.builder();
		for (BindGroupLayout layout : layouts) {
			builder.withBindGroupLayout(layout);
		}
		if (vertices != null) {
			builder.withVertexBinding(0, vertices);
			if (vertices == FORMAT) {
				builder.withVertexBinding(1, PREVIOUS);
			}
		}
		return builder
			.withLocation(Identifier.fromNamespaceAndPath("vectorius", "pipeline/" + vertexShader + "_" + name))
			.withVertexShader(Identifier.fromNamespaceAndPath("vectorius", "core/" + vertexShader))
			.withFragmentShader(Identifier.fromNamespaceAndPath("vectorius", "core/" + name))
			.withPrimitiveTopology(vertexShader.startsWith("frame_scatter") ? PrimitiveTopology.POINTS : PrimitiveTopology.QUADS)
			.withCull(false)
			.withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, true))
			.withColorTargetState(new ColorTargetState(Optional.empty(),
				ColorTargetState.WRITE_ALL))
			.build();
	}

	/** Keeps what {@code target} holds and starts {@code depth} empty. */
	public RenderPass begin(GpuTextureView target, GpuTextureView depth) {
		return begin(target, depth, true);
	}

	public RenderPass begin(GpuTextureView target, GpuTextureView depth, boolean clearDepth) {
		RenderPass pass = RenderSystem.getDevice().createCommandEncoder()
			.createRenderPass(() -> "Vectorius " + name, passLayout, target, Optional.empty(), depth, clearDepth ? OptionalDouble.of(0) : OptionalDouble.empty());
		if (packPipeline == null || IrisDepth.current() != null) {
			pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline, pass.activeSubpass()));
			return pass;
		}
		CompiledRenderPipeline pack = RenderSystem.getCompiledPipelineNullable(packPipeline, pass.activeSubpass());
		if (pack == null) {
			PackClouds.giveUp();
			pack = RenderSystem.getCompiledPipeline(packPipeline, pass.activeSubpass());
		}
		pass.setPipeline(pack);
		RenderSystem.bindDefaultUniforms(pass);
		return pass;
	}
}
