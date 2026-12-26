/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.compat.dh;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.seibel.distanthorizons.api.DhApi;
import com.seibel.distanthorizons.api.enums.config.EDhApiDepthRange;
import com.seibel.distanthorizons.common.render.blaze.wrappers.texture.IDhBlazeTexture;
import com.seibel.distanthorizons.api.methods.events.abstractEvents.DhApiBeforeApplyShaderRenderEvent;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiCancelableEventParam;
import com.seibel.distanthorizons.api.methods.events.sharedParameterObjects.DhApiRenderParam;
import com.seibel.distanthorizons.core.config.Config;
import dev.vectorius.Vectorius;
import dev.vectorius.compat.Loader;
import net.irisshaders.iris.api.v0.IrisApi;
import net.irisshaders.iris.compat.dh.DHCompat;
import net.irisshaders.iris.compat.dh.DHCompatInternal;
import net.irisshaders.iris.uniforms.CapturedRenderingState;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.jspecify.annotations.Nullable;

/**
 * What Distant Horizons drew this frame. It never touches the depth of the level, so the level alone says that there
 * is sky where its terrain is.
 *
 * @param opaque without its water; the same as {@code depth} when nobody knows
 * @param toPosition NDC xy and the number in the texture -> position relative to the camera
 */
public record LodDepth(GpuTextureView depth, GpuTextureView opaque, Matrix4d toPosition, float far) {
	private static final boolean PRESENT = Loader.isLoaded("distanthorizons");
	private static final boolean IRIS = Loader.isLoaded("iris");

	public static void init() {
		if (PRESENT) {
			Lookup.listen();
		}
	}

	/** Once per frame, after the level. Null when it did not draw anything, or in a way this cannot read. */
	public static @Nullable LodDepth take() {
		return PRESENT ? Lookup.take() : null;
	}

	/**
	 * It smooths its terrain over several frames on its own, which moves it and leaves nothing to upscale from.
	 * The setting the player saved stays as it was.
	 */
	public static void allowAntiAliasing(boolean allowed) {
		if (PRESENT) {
			Lookup.allowAntiAliasing(allowed);
		}
	}

	/** Separate classes so that no optional mod is ever loaded when it is not installed. */
	private static final class Lookup {
		private static boolean drawn;
		private static boolean antiAliasingAllowed = true;
		private static float far;
		private static final Matrix4d fromPosition = new Matrix4d();
		private static boolean zeroToOne;

		static void listen() {
			DhApi.events.bind(DhApiBeforeApplyShaderRenderEvent.class, new DhApiBeforeApplyShaderRenderEvent() {
				@Override
				public void beforeRender(DhApiCancelableEventParam<DhApiRenderParam> event) {
					DhApiRenderParam param = event.value;
					drawn = true;
					far = param.farClipPlane;
					// Theirs are written row by row.
					fromPosition.set(new Matrix4f().setTransposed(param.dhProjectionMatrix.getValuesAsArray()))
						.mul(new Matrix4f().setTransposed(param.dhModelViewMatrix.getValuesAsArray()));
					zeroToOne = param.renderDefinition.getDepthRange() == EDhApiDepthRange.ZERO_TO_POS_ONE;
				}
			});
		}

		static @Nullable LodDepth take() {
			if (!drawn) {
				return null;
			}
			drawn = false;
			if (IRIS && WithIris.shaders()) {
				return WithIris.take();
			}
			// The old renderer of its own only has names of OpenGL textures.
			if (DhApi.Delayed.renderProxy.getDhDepthTextureBlazeWrapper().payload instanceof IDhBlazeTexture texture
				&& texture.getTextureView() instanceof GpuTextureView view) {
				Matrix4d toPosition = fromPosition.invert(new Matrix4d());
				return new LodDepth(view, view, zeroToOne ? toPosition : toPosition.translate(0, 0, -1).scale(1, 1, 2), far);
			}
			return null;
		}

		static void allowAntiAliasing(boolean allowed) {
			if (allowed != antiAliasingAllowed) {
				antiAliasingAllowed = allowed;
				Config.Client.Advanced.Graphics.enableAntiAliasing.setApiValueWithoutFiringEvents(allowed ? null : false, "Vectorius");
			}
		}
	}

	/** With a shader pack it is Iris that draws all of it, into textures of its own. */
	private static final class WithIris {
		static boolean shaders() {
			return IrisApi.getInstance().isShaderPackInUse();
		}

		static @Nullable LodDepth take() {
			DHCompatInternal compat = DHCompatInternal.current();
			if (compat == null || compat.incompatiblePack()) {
				return null;
			}
			Matrix4f moved = Vectorius.upscaler().jitter().apply(LodProjection.last(), new Matrix4f());
			Matrix4d toPosition = new Matrix4d(moved).mul(new Matrix4d(CapturedRenderingState.INSTANCE.getGbufferModelView())).invert();
			// Packs draw with 0 near and 1 far, and Iris turns that around.
			return new LodDepth(compat.getDepthTexture(false), compat.getDepthTexture(true), toPosition.translate(0, 0, 1).scale(1, 1, -2),
				DHCompat.getFarPlane());
		}
	}
}
