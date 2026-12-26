/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.upscale;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.buffers.Std140SizeCalculator;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import net.minecraft.client.renderer.MappableRingBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.vectorius.compat.FullscreenPass;
import dev.vectorius.compat.dh.LodDepth;
import dev.vectorius.compat.iris.IrisDepth;
import dev.vectorius.compat.iris.PackAntiAliasing;
import dev.vectorius.mixin.upscale.LevelRendererAccessor;
import dev.vectorius.mixin.upscale.RenderTargetAccessor;
import dev.vectorius.render.Target;
import dev.vectorius.render.VelocityRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.ref.WeakReference;

/**
 * Has the level drawn into a smaller picture and then turns it into one of the size of the screen. Everything
 * that draws the level asks the main target of the game for its size and its textures, so while the level is
 * drawn that target simply has other ones. The interface never notices.
 */
public final class Upscaler {
	private static final Logger LOG = LoggerFactory.getLogger("Vectorius");
	private static final float NEAR = 0.05F;
	/** On top of what the size asks for: many moved frames show more than one of the size of the screen. */
	public static final float MIP_BIAS = -1;

	/** Test hook: what upscaling looks like when something is missing or wrong. */
	public enum Fault {
		NONE, JITTER_REVERSED, JITTER_X_REVERSED, JITTER_Y_REVERSED, NO_VECTORS, NO_HISTORY, NO_JITTER
	}

	private static final int LEAST_WIDTH = 540;
	private static final int LEAST_HEIGHT = 260;
	private Fault fault = Fault.NONE;
	private @Nullable Target noVectors;
	private @Nullable Jitter plain;

	private final UpscaleSettings settings = UpscaleSettings.load();
	private @Nullable FullscreenPass depthPass;
	private @Nullable FullscreenPass outlinePass;
	private @Nullable MappableRingBuffer outlineUniforms;
	private @Nullable Scaler method;
	private UpscaleSettings.@Nullable Method created;
	private @Nullable Sharpening sharpening;
	private @Nullable Comparison comparison;
	private boolean comparing;
	private final GpuTimer timer = new GpuTimer();
	private @Nullable TextureTarget small;
	/** Stays until the next frame, for what is drawn after the level. */
	private boolean drawing;
	/** Only while the small target is in the place of the main one. */
	private boolean inside;
	private Jitter jitter = Jitter.NONE;
	private Jitter previousJitter = Jitter.NONE;
	private int frame;
	private long lastTime;
	private boolean reset = true;
	private final Retry retry = new Retry();
	private boolean stale;
	private WeakReference<Object> pipeline = new WeakReference<>(null);
	private float verticalFov = 1;
	private float mipBias;
	private @Nullable Float extraMipBias = MIP_BIAS;

	public UpscaleSettings settings() {
		return settings;
	}

	/** Whether the level being drawn, or just drawn, goes through here. */
	public boolean isDrawing() {
		return drawing;
	}

	public Jitter jitter() {
		return drawing ? jitter : Jitter.NONE;
	}

	/** Of the frame before; none if that one was not moved. */
	public Jitter previousJitter() {
		return drawing ? previousJitter : Jitter.NONE;
	}

	/** Added to the mip level of every texture of the level; 0 when it is not being drawn. */
	public float mipBias() {
		return inside ? mipBias : 0;
	}

	/** What is doing the work, for the player to see. */
	public String methodName() {
		return method == null ? "-" : method.name();
	}

	/** Pixels of the level, or 0 while it has those of the screen. */
	public int renderWidth() {
		return small == null ? 0 : small.width;
	}

	public int renderHeight() {
		return small == null ? 0 : small.height;
	}

	/** Measures what turning one picture into the other takes. */
	public GpuTimer timer() {
		return timer;
	}

	/** Leaves the right half of the screen as it was drawn, only made bigger. */
	public void setComparing(boolean comparing) {
		this.comparing = comparing;
	}

	/** Before anything of the level is drawn. */
	public void beginLevel(RenderTarget main, LevelRenderer level, VelocityRenderer vectors, boolean panorama) {
		drawing = false;
		boolean off = settings.method == UpscaleSettings.Method.OFF || panorama || main.getColorTexture() == null;
		boolean temporal = settings.method.isTemporal();
		LodDepth.allowAntiAliasing(off || !temporal);
		if (off) {
			stop(main, level);
			return;
		}
		Object current = IrisDepth.pipeline();
		if (stale || !pipeline.refersTo(current)) {
			stale = false;
			pipeline = new WeakReference<>(current);
			vectors.reset();
			stop(main, level);
		}
		float ratio = IrisDepth.current() == null ? settings.ratio() : allowed(settings.ratio(), main.width, main.height);
		int width = Math.max(1, Math.round(main.width / ratio));
		int height = Math.max(1, Math.round(main.height / ratio));
		RenderTargetAccessor formats = (RenderTargetAccessor) main;
		if (small == null || small.width != width || small.height != height) {
			if (small != null) {
				small.destroyBuffers();
			}
			small = new TextureTarget("Vectorius small level", width, height, formats.vectorius$colorFormat(), formats.vectorius$depthFormat());
			announce(main);
			reset = true;
		}
		fitOutlines(level, width, height);
		previousJitter = jitter;
		jitter = plain != null ? plain : !temporal || fault == Fault.NO_JITTER ? Jitter.NONE : Jitter.of(frame++, ratio, width, height);
		swap(main);
		mipBias = extraMipBias == null ? 0 : (temporal ? extraMipBias : 0) - (float) (Math.log(ratio) / Math.log(2));
		drawing = true;
		inside = true;
	}

	/** Many packs keep tables of the sky in a corner of their pictures, and with fewer pixels than this they do not fit. */
	static float allowed(float ratio, int width, int height) {
		return Math.clamp(Math.min((float) width / LEAST_WIDTH, (float) height / LEAST_HEIGHT), 1, ratio);
	}

	/** Remembers what the projection was like and moves it by a fraction of a pixel. */
	public void moveProjection(Matrix4f projection) {
		if (drawing) {
			verticalFov = (float) (2 * Math.atan(1 / Math.abs(projection.m11())));
			jitter.apply(projection, projection);
		}
	}

	/** The hand has its own projection when Iris draws it with the level. */
	public void moveHand(Matrix4f projection) {
		jitter().apply(projection, projection);
	}

	/** Once the level is drawn and its vectors are known. The main target has the size of the screen again after this. */
	public void endLevel(RenderTarget main, VelocityRenderer vectors, float far) {
		if (!drawing) {
			return;
		}
		inside = false;
		swap(main);
		long now = System.nanoTime();
		float milliseconds = Math.clamp((now - lastTime) / 1e6F, 0.1F, 200F);
		lastTime = now;
		GpuTextureView velocity = vectors.velocityView();
		GpuTextureView reactive = vectors.reactiveView();
		if (velocity == null || reactive == null) {
			return;
		}
		if (plain != null) {
			RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(small.getColorTexture(), main.getColorTexture(), 0, 0, 0, 0, 0, main.width, main.height);
			return;
		}
		boolean x = fault == Fault.JITTER_REVERSED || fault == Fault.JITTER_X_REVERSED;
		boolean y = fault == Fault.JITTER_REVERSED || fault == Fault.JITTER_Y_REVERSED;
		Jitter told = new Jitter(x ? -jitter.x() : jitter.x(), y ? -jitter.y() : jitter.y(), jitter.width(), jitter.height());
		if (fault == Fault.NO_VECTORS) {
			velocity = noVectors();
		}
		VelocityRenderer.UpscalerDepth depth = vectors.upscalerDepth(small.getDepthTextureView(), far);
		boolean fresh = reset || !vectors.isHistoryValid() || fault == Fault.NO_HISTORY;
		reset = false;
		Scaler scaler = method();
		boolean sharpen = settings.sharpness > 0;
		if (sharpen && sharpening == null) {
			sharpening = new Sharpening();
		}
		Scaler.Frame inputs = new Scaler.Frame(small, small.getColorTextureView(), sharpen ? sharpening.input(main.width, main.height) : main.getColorTextureView(), depth.view(), velocity, reactive,
			told, fresh, milliseconds, verticalFov, NEAR, depth.far());
		timer.begin();
		try {
			scaler.upscale(inputs);
		} catch (RuntimeException e) {
			if (scaler instanceof BuiltInUpscaler) {
				throw e;
			}
			LOG.error("{} failed, going on without it", methodName(), e);
			retry.failed(now);
			replace(new BuiltInUpscaler());
			method.upscale(inputs);
		}
		if (sharpen) {
			sharpening.sharpen(main.getColorTextureView(), settings.sharpness, method instanceof BuiltInUpscaler);
		}
		upscaleDepth(main);
		timer.end();
		if (comparing) {
			if (comparison == null) {
				comparison = new Comparison();
			}
			comparison.draw(small, jitter, main.getColorTextureView());
		}
	}

	/** After the level, over the finished picture. */
	public void drawOutlines(RenderTarget outlines, RenderTarget main) {
		if (outlinePass == null) {
			outlinePass = new FullscreenPass("upscale_outline", GpuFormat.RGBA8_UNORM, true, BindGroupLayout.builder()
				.withUniform("VectoriusOutline", UniformType.UNIFORM_BUFFER).withUniform("OutlineSampler", UniformType.COMBINED_IMAGE_SAMPLER).build());
			outlineUniforms = new MappableRingBuffer(() -> "Vectorius outline", GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_MAP_WRITE,
				new Std140SizeCalculator().putVec4().get());
		}
		outlineUniforms.rotate();
		GpuBuffer buffer = outlineUniforms.currentBuffer();
		try (GpuBufferSlice.MappedView view = buffer.map(false, true)) {
			Std140Builder.intoBuffer(view.data()).putVec4(outlines.width, outlines.height, jitter.x(), jitter.y());
		}
		try (RenderPass pass = outlinePass.begin(main.getColorTextureView())) {
			pass.setUniform("VectoriusOutline", buffer);
			pass.setUniform("OutlineSampler", outlines.getColorTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
			pass.draw(3, 1, 0, 0);
		}
	}

	public void setFault(Fault fault) {
		this.fault = fault;
	}

	/** Test hook: shows what is drawn as it is, moved this much. Only at the size of the screen. */
	public void setPlain(@Nullable Jitter plain) {
		this.plain = plain;
	}

	/** Test hook; null leaves the textures as the game would have them. */
	public void setExtraMipBias(@Nullable Float bias) {
		extraMipBias = bias;
	}

	private GpuTextureView noVectors() {
		if (noVectors == null) {
			noVectors = new Target("Vectorius no vectors");
		}
		if (noVectors.ensure(GpuFormat.RG16_FLOAT, small.width, small.height)) {
			RenderSystem.getDevice().createCommandEncoder().clearColorTexture(noVectors.texture(), new Vector4f(0));
		}
		return noVectors.view();
	}

	/** The level is about to look different for reasons no vector knows, so nothing of before is kept. */
	public void startOver() {
		stale = true;
	}

	/** After changing the settings. */
	public void settingsChanged() {
		retry.reset();
		startOver();
		PackAntiAliasing.refresh();
	}

	private Scaler method() {
		if (created != settings.method) {
			retry.reset();
		}
		if (method == null || created != settings.method || retry.isDue(System.nanoTime())) {
			created = settings.method;
			replace(Scalers.create(created));
		}
		return method;
	}

	private void replace(Scaler next) {
		if (method != null) {
			method.close();
		}
		method = next;
		LOG.info("Upscaling with {}", next.name());
	}

	/** The game ends. */
	public void close() {
		closeMethod();
		if (small != null) {
			small.destroyBuffers();
			small = null;
		}
		if (comparison != null) {
			comparison.close();
			comparison = null;
		}
		if (outlineUniforms != null) {
			outlineUniforms.close();
			outlineUniforms = null;
		}
		if (noVectors != null) {
			noVectors.close();
			noVectors = null;
		}
		timer.close();
	}

	private void closeMethod() {
		if (method != null) {
			method.close();
			method = null;
		}
		if (sharpening != null) {
			sharpening.close();
			sharpening = null;
		}
	}

	private void stop(RenderTarget main, LevelRenderer level) {
		if (small == null) {
			return;
		}
		small.destroyBuffers();
		small = null;
		announce(main);
		closeMethod();
		fitOutlines(level, main.width, main.height);
	}

	/** Iris only looks at the textures again after the target was really resized. */
	private static void announce(RenderTarget main) {
		main.resize(main.width, main.height);
	}

	/** Glowing outlines are drawn next to the level and share its depth, so they need its size. */
	private static void fitOutlines(LevelRenderer level, int width, int height) {
		RenderTarget outlines = ((LevelRendererAccessor) level).vectorius$entityOutlineTarget();
		if (outlines.width != width || outlines.height != height) {
			outlines.resize(width, height);
		}
	}

	private void swap(RenderTarget main) {
		RenderTarget other = small;
		int width = main.width;
		int height = main.height;
		GpuTexture color = main.getColorTexture();
		GpuTextureView colorView = main.getColorTextureView();
		GpuTexture depth = main.getDepthTexture();
		GpuTextureView depthView = main.getDepthTextureView();
		set(main, other.width, other.height, other.getColorTexture(), other.getColorTextureView(), other.getDepthTexture(), other.getDepthTextureView());
		set(other, width, height, color, colorView, depth, depthView);
	}

	private static void set(RenderTarget target, int width, int height, GpuTexture color, GpuTextureView colorView, GpuTexture depth, GpuTextureView depthView) {
		target.width = width;
		target.height = height;
		RenderTargetAccessor fields = (RenderTargetAccessor) target;
		fields.vectorius$setColor(color);
		fields.vectorius$setColorView(colorView);
		fields.vectorius$setDepth(depth);
		fields.vectorius$setDepthView(depthView);
	}

	private void upscaleDepth(RenderTarget main) {
		if (depthPass == null) {
			depthPass = FullscreenPass.depth("upscale_depth",
				BindGroupLayout.builder().withUniform("DepthSampler", UniformType.COMBINED_IMAGE_SAMPLER).build());
		}
		try (RenderPass pass = depthPass.beginDepth(main.getDepthTextureView())) {
			pass.setUniform("DepthSampler", small.getDepthTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
			pass.draw(3, 1, 0, 0);
		}
	}
}
