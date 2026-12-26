/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.iris;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.vectorius.compat.Loader;
import dev.vectorius.compat.iris.mixin.IrisRenderingPipelineAccessor;
import dev.vectorius.compat.iris.mixin.ProgramDirectivesAccessor;
import dev.vectorius.compat.iris.mixin.ProgramSourceAccessor;
import dev.vectorius.compat.iris.mixin.RenderTargetSettingsAccessor;
import net.irisshaders.iris.Iris;
import net.irisshaders.iris.gl.blending.BlendMode;
import net.irisshaders.iris.gl.blending.BufferBlendInformation;
import net.irisshaders.iris.gl.texture.InternalTextureFormat;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.pipeline.programs.ExtendedShader;
import net.irisshaders.iris.pipeline.programs.ShaderKey;
import net.irisshaders.iris.pipeline.programs.ShaderSupplier;
import net.irisshaders.iris.shaderpack.programs.ProgramSource;
import net.irisshaders.iris.shaderpack.properties.ProgramDirectives;
import net.irisshaders.iris.targets.RenderTargets;
import org.jspecify.annotations.Nullable;
import org.lwjgl.opengl.GL11C;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import java.util.function.UnaryOperator;

/**
 * What the shader pack moves by itself. In each view, xy: how far on screen the surface was a frame ago because of its
 * own animation, z: its distance, to know if it is still what shows, w: how much further away it was, relative to
 * that, and more than four where it rains or snows. The marks only exist in tests.
 */
public record ShaderMotion(GpuTextureView opaque, GpuTextureView translucent, boolean weather,
	@Nullable Marks marks) {
	/** Test only: the texel of the atlas in each pixel, and how it changes from one to the next. */
	public record Marks(GpuTextureView opaque, GpuTextureView translucent, GpuTextureView opaqueSlopes, GpuTextureView translucentSlopes) {
	}

	private static final Logger LOG = LoggerFactory.getLogger("Vectorius");
	private static final boolean PRESENT = Loader.isLoaded("iris");
	/** Way out for a pack that does not take it well: -Dvectorius.shaderMotion=false. */
	private static final boolean ENABLED = !"false".equals(System.getProperty("vectorius.shaderMotion"));

	public static @Nullable ShaderMotion current() {
		return PRESENT ? Lookup.find() : null;
	}

	/** Separate class so that Iris is never loaded when it is not installed. */
	public static final class Lookup {
		/** Packs may use 32 buffers, and start from the first. */
		private static final int OPAQUE = 31;
		private static final int TRANSLUCENT = 30;

		/** Test only: what each pixel shows, in the buffers before. */
		private static final boolean MARKS = Boolean.getBoolean("vectorius.test.marks");
		private static final int OPAQUE_MARKS = 29;
		private static final int TRANSLUCENT_MARKS = 28;
		private static final int OPAQUE_SLOPES = 27;
		private static final int TRANSLUCENT_SLOPES = 26;

		private static WeakReference<IrisRenderingPipeline> weatherOwner = new WeakReference<>(null);

		private Lookup() {
		}

		static @Nullable ShaderMotion find() {
			if (!(Iris.getPipelineManager().getPipelineNullable() instanceof IrisRenderingPipeline pipeline)) {
				return null;
			}
			var targets = ((IrisRenderingPipelineAccessor) pipeline).vectorius$renderTargets();
			var opaque = targets.get(OPAQUE);
			var translucent = targets.get(TRANSLUCENT);
			if (opaque == null || translucent == null) {
				return null;
			}
			return new ShaderMotion(opaque.getTextureView(false, false), translucent.getTextureView(false, false), weatherOwner.refersTo(pipeline),
				MARKS ? new Marks(view(targets, OPAQUE_MARKS), view(targets, TRANSLUCENT_MARKS), view(targets, OPAQUE_SLOPES), view(targets, TRANSLUCENT_SLOPES)) : null);
		}

		private static GpuTextureView view(RenderTargets targets, int index) {
			return targets.get(index).getTextureView(false, false);
		}

		/** Loads the program that also writes its motion, or the one of the pack if that is not possible. */
		public static ShaderSupplier create(IrisRenderingPipeline pipeline, ShaderKey key, ProgramSource source, Function<ProgramSource, ShaderSupplier> load) {
			Function<ProgramSource, ShaderSupplier> moved = program -> attempt("move", key, program, Lookup::withJitter, load, () -> { });
			return attempt("follow", key, source, program -> patch(pipeline, key, program), moved, () -> {
				if (key == ShaderKey.WEATHER) {
					weatherOwner = new WeakReference<>(pipeline);
				}
			});
		}

		private static ShaderSupplier attempt(String what, ShaderKey key, ProgramSource source, UnaryOperator<ProgramSource> patch,
			Function<ProgramSource, ShaderSupplier> load, Runnable whenPatched) {
			ShaderSupplier result;
			try {
				ProgramSource patched = patch.apply(source);
				if (patched == source) {
					return load.apply(source);
				}
				result = load.apply(patched);
			} catch (RuntimeException e) {
				LOG.warn("Shader pack: cannot {} {}", what, key, e);
				return load.apply(source);
			}
			return new ShaderSupplier(key, () -> {
				ExtendedShader shader;
				try {
					shader = result.shader().get();
				} catch (RuntimeException e) {
					LOG.warn("Shader pack: cannot {} {}", what, key, e);
					return load.apply(source).shader().get();
				}
				whenPatched.run();
				return shader;
			});
		}

		private static ProgramSource withJitter(ProgramSource source) {
			if (!PackAntiAliasing.isOff()) {
				return source;
			}
			ShaderSourcePatcher.Stages moved = ShaderSourcePatcher.withJitter(stages(source));
			return moved == null ? source : with(source, moved, source.getFragmentSource().orElseThrow(), source.getDirectives());
		}

		private static ShaderSourcePatcher.Stages stages(ProgramSource source) {
			return new ShaderSourcePatcher.Stages(source.getVertexSource().orElseThrow(), source.getTessControlSource().orElse(null),
				source.getTessEvalSource().orElse(null), source.getGeometrySource().orElse(null));
		}

		private static ProgramSource with(ProgramSource source, ShaderSourcePatcher.Stages stages, String fragment, ProgramDirectives directives) {
			return ProgramSourceAccessor.vectorius$create(source.getName(), stages.vertex(), stages.geometry(), stages.control(), stages.evaluation(),
				fragment, directives, source.getParent());
		}

		private static ProgramSource patch(IrisRenderingPipeline pipeline, ShaderKey key, ProgramSource source) {
			boolean weather = key == ShaderKey.WEATHER;
			boolean translucent = key == ShaderKey.SODIUM_TERRAIN_TRANSLUCENT;
			if (!ENABLED || !weather && !translucent && key != ShaderKey.SODIUM_TERRAIN_SOLID && key != ShaderKey.SODIUM_TERRAIN_CUTOUT) {
				return source;
			}
			int[] buffers = source.getDirectives().getDrawBuffers();
			for (int buffer : buffers) {
				if (buffer == OPAQUE || buffer == TRANSLUCENT) {
					LOG.info("Shader motion: the pack uses buffer {} itself", buffer);
					return source;
				}
			}
			ShaderSourcePatcher.Stages stages = stages(source);
			String fragment = source.getFragmentSource().orElseThrow();
			ShaderSourcePatcher.Program program = weather ? ShaderSourcePatcher.withCoverage(stages, fragment, buffers.length)
				: ShaderSourcePatcher.withMotion(stages, fragment, buffers.length, MARKS);
			if (program == null) {
				LOG.info("Shader motion: nothing to follow in {}", key);
				return source;
			}

			prepareBuffer(pipeline, OPAQUE, InternalTextureFormat.RGBA16F);
			prepareBuffer(pipeline, TRANSLUCENT, InternalTextureFormat.RGBA16F);
			int target = weather || translucent ? TRANSLUCENT : OPAQUE;
			// What grows out of the ground has nothing of the atlas to be recognised by.
			boolean marks = MARKS && !weather && stages.geometry() == null;
			int[] extended = Arrays.copyOf(buffers, buffers.length + (marks ? 3 : 1));
			extended[buffers.length] = target;
			List<BufferBlendInformation> blends = new ArrayList<>(source.getDirectives().getBufferBlendOverrides());
			// Rain is drawn over water that already wrote its motion: only alpha may change.
			blends.add(new BufferBlendInformation(target, weather ? new BlendMode(GL11C.GL_ZERO, GL11C.GL_ONE, GL11C.GL_ONE, GL11C.GL_ONE) : null));
			if (marks) {
				for (int buffer = TRANSLUCENT_SLOPES; buffer <= OPAQUE_MARKS; buffer++) {
					prepareBuffer(pipeline, buffer, InternalTextureFormat.RGBA32F);
				}
				extended[buffers.length + 1] = translucent ? TRANSLUCENT_MARKS : OPAQUE_MARKS;
				extended[buffers.length + 2] = translucent ? TRANSLUCENT_SLOPES : OPAQUE_SLOPES;
				blends.add(new BufferBlendInformation(extended[buffers.length + 1], null));
				blends.add(new BufferBlendInformation(extended[buffers.length + 2], null));
			}
			var directives = source.getDirectives().withOverriddenDrawBuffers(extended);
			((ProgramDirectivesAccessor) directives).vectorius$setBufferBlendInformations(blends);
			LOG.info("Shader motion: following {}", key);
			return with(source, program.stages(), program.fragment(), directives);
		}

		private static void prepareBuffer(IrisRenderingPipeline pipeline, int index, InternalTextureFormat format) {
			var accessor = (IrisRenderingPipelineAccessor) pipeline;
			var settings = accessor.vectorius$packDirectives().getRenderTargetDirectives().getRenderTargetSettings().get(index);
			((RenderTargetSettingsAccessor) (Object) settings).vectorius$setRequestedFormat(format);
			accessor.vectorius$renderTargets().createIfUnsure(index);
		}
	}
}
