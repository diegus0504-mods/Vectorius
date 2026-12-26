/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.vectorius.Vectorius;
import dev.vectorius.compat.FullscreenPass;
import dev.vectorius.compat.MovedQuadsPass;
import dev.vectorius.compat.dh.LodClouds;
import dev.vectorius.compat.dh.LodDepth;
import dev.vectorius.compat.iris.IrisDepth;
import dev.vectorius.upscale.Jitter;
import dev.vectorius.compat.iris.ShaderMotion;
import dev.vectorius.core.CameraFrame;
import dev.vectorius.core.CameraHistory;
import dev.vectorius.core.CloudSheet;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

import java.util.List;

/** Produces the velocity texture once the level has been drawn, and adds the hand to it. */
public final class VelocityRenderer {
	private static final Vector4f NOTHING = new Vector4f(0);

	private final CameraHistory history = new CameraHistory();
	private final Matrix4f projection = new Matrix4f();
	private final Matrix4f reprojection = new Matrix4f();
	private final Matrix4f hand = new Matrix4f();
	private final Matrix4f previousHand = new Matrix4f();

	/** Vectors of whatever is in front, translucent or not. */
	private final Target surface = new Target("Vectorius surface velocity");
	/** Vectors as if nothing translucent had been drawn. */
	private final Target behind = new Target("Vectorius velocity behind translucents");
	private final Target velocity = new Target("Vectorius velocity");
	private final Target opaqueDepth = new Target("Vectorius opaque depth");
	private final Target previousColor = new Target("Vectorius previous color");
	private final Target reactive = new Target("Vectorius reactive");
	private final Target changed = new Target("Vectorius changed pictures");
	private Target weatherOpacity = new Target("Vectorius weather opacity");
	private Target previousWeather = new Target("Vectorius previous weather opacity");
	private GpuTextureView currentWeatherView;
	private GpuTextureView previousWeatherView;
	private final Target noMotion = new Target("Vectorius no shader motion");
	private final Target handPassDepth = new Target("Vectorius hand pass depth");
	private final Target objectPassDepth = new Target("Vectorius object pass depth");

	private final FullscreenPass cameraPass = new FullscreenPass("camera_velocity", GpuFormat.RG16_FLOAT, false,
		layout("DepthSampler", "BeforeHandSampler", "AfterHandSampler", "TranslucentMotionSampler", "OpaqueMotionSampler"));
	private final MovedQuadsPass objectPass = new MovedQuadsPass("object_velocity", GpuFormat.RG16_FLOAT, layout("DepthSampler"));
	private final MovedQuadsPass cloudPass = MovedQuadsPass.clouds("object_velocity", GpuFormat.RG16_FLOAT, layout("DepthSampler"));
	private final MovedQuadsPass weatherOnDepth = MovedQuadsPass.weather("weather_on_depth", GpuFormat.R8_UNORM, layout("WeatherSampler"));
	private final MovedQuadsPass weatherPass = MovedQuadsPass.weather("weather_opacity", GpuFormat.R8_UNORM, layout("DepthSampler", "WeatherSampler"));
	private final MovedQuadsPass changedPass = new MovedQuadsPass("changed", GpuFormat.R8_UNORM, layout("DepthSampler"));
	private final MovedQuadsPass notReactivePass = new MovedQuadsPass("not_reactive", GpuFormat.R8_UNORM, layout("DepthSampler"));
	private final MovedQuadsPass handMotionPass = new MovedQuadsPass("object_motion", GpuFormat.RGBA16_FLOAT, layout("DepthSampler"));
	private final FullscreenPass weatherWherePass = new FullscreenPass("weather_where", GpuFormat.R8_UNORM, false, layout("MotionSampler"));
	private final FullscreenPass reactivePass = new FullscreenPass("reactive", GpuFormat.RG16_FLOAT, false, layout("SurfaceSampler", "BehindSampler",
		"DepthSampler", "OpaqueDepthSampler", "ColorSampler", "PreviousColorSampler", "WeatherSampler", "PreviousWeatherSampler", "ChangedSampler"), GpuFormat.R8_UNORM);
	private final FullscreenPass debugPass = new FullscreenPass("debug_velocity", GpuFormat.RGBA8_UNORM, true,
		layout("VelocitySampler", "ReactiveSampler"));
	private final CloudMotion clouds = new CloudMotion();
	private final WeatherQuads weather = new WeatherQuads();
	private final MovedQuads movedQuads = new MovedQuads();
	private final MovedQuads handQuads = new MovedQuads();

	private @Nullable SkyFlow skyFlow;
	private @Nullable LodPass lodPass;
	private LodPass.@Nullable Drawn lods;
	private @Nullable FrameUniforms uniforms;
	private @Nullable FrameUniforms cloudUniforms;
	private @Nullable FrameUniforms handUniforms;
	private @Nullable FrameUniforms newHandUniforms;
	private @Nullable Probes probes;
	private boolean enabled = true;
	private boolean objects = true;
	private boolean followClouds = true;
	private boolean followShaders = true;
	private boolean followLods = true;
	private boolean debug;
	private boolean historyValid;
	private @Nullable GpuTextureView frameDepth;
	private boolean opaqueCaptured;
	private boolean handCaptured;
	private boolean handWasCaptured;

	/** Everything the tests can look at. */
	public record Probes(ReprojectionProbe surface, ReprojectionProbe behind, ReprojectionProbe hand, TranslucencyProbe translucency, ReactiveProbe reactive,
		WavingProbe waving) {
	}

	/** The clouds of this frame, with the matrix that knows where the wind brought them from. */
	record CloudPass(CloudMotion clouds, GpuBuffer uniforms) {
	}

	/** What the hand was drawn with; {@code fresh} makes an item that was not there before stand still. */
	record HandPass(MovedQuads quads, GpuBuffer uniforms, GpuBuffer fresh) {
	}

	static BindGroupLayout layout(String... samplers) {
		BindGroupLayout.Builder builder = BindGroupLayout.builder().withUniform(FrameUniforms.NAME, UniformType.UNIFORM_BUFFER);
		for (String sampler : samplers) {
			builder.withUniform(sampler, UniformType.COMBINED_IMAGE_SAMPLER);
		}
		return builder.build();
	}

	static GpuSampler nearest() {
		return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
	}

	static GpuSampler linear() {
		return RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
	}

	public CloudMotion clouds() {
		return clouds;
	}

	public WeatherQuads weather() {
		return weather;
	}

	/** What the upscaler should know about distances: the depth of the level if there is nothing beyond it. */
	public UpscalerDepth upscalerDepth(GpuTextureView level, float far) {
		if (lods == null || uniforms == null) {
			return new UpscalerDepth(level, far);
		}
		return new UpscalerDepth(lodPass.upscalerDepth(uniforms.current(), lods.depth()), lods.far());
	}

	/** Until where there is something, in blocks, if the level ends there. */
	public float farthest(float far) {
		return lods == null ? far : lods.far();
	}

	public record UpscalerDepth(GpuTextureView view, float far) {
	}

	public void beginFrame() {
		clouds.beginFrame();
		weather.beginFrame();
	}

	/** The projection the level is about to be drawn with, view bobbing included. */
	public void captureProjection(Matrix4fc levelProjection) {
		projection.set(levelProjection);
	}

	/** Everything the hand is multiplied with on its way to the screen this frame. */
	public void captureHand(Matrix4fc viewProjection) {
		hand.set(viewProjection);
		handCaptured = true;
	}

	/** Iris keeps its own copy of what {@link #captureOpaque} would copy. */
	public boolean wantsOpaque() {
		return enabled && IrisDepth.current() == null;
	}

	/** Between the last solid thing and the first translucent one, outside of any render pass. */
	public void captureOpaque(RenderTarget main) {
		GpuTexture depth = main.getDepthTexture();
		opaqueDepth.ensure(depth.getFormat(), main.width, main.height);
		RenderSystem.getDevice().createCommandEncoder()
			.copyTextureToTexture(depth, opaqueDepth.texture(), 0, 0, 0, 0, 0, main.width, main.height);
		opaqueCaptured = true;
	}

	/**
	 * The view matrix is read here and not earlier because Iris moves view bobbing from the
	 * projection into it while the level renders. The product is right either way.
	 */
	public void afterLevel(CameraRenderState camera, RenderTarget main) {
		LodDepth drawnLods = LodDepth.take();
		List<LodClouds.Layer> lodClouds = LodClouds.current().take();
		lods = null;
		frameDepth = null;
		GpuTextureView depth = main.getDepthTextureView();
		GpuTextureView color = main.getColorTextureView();
		if (!enabled || depth == null || color == null) {
			return;
		}
		if (uniforms == null) {
			uniforms = new FrameUniforms();
		}

		history.push(new CameraFrame(new Matrix4f(projection).mul(camera.viewRotationMatrix),
			camera.pos.x, camera.pos.y, camera.pos.z, main.width, main.height));
		historyValid = history.isValid();
		history.currentToPreviousClip(reprojection);
		IrisDepth iris = IrisDepth.current();
		// A shader pack may draw rain anywhere: many tilt it with the wind. And a mod or a resource pack may have
		// replaced the rain of the game with its own.
		boolean hasWeather = !weather.isEmpty();
		ClientLevel world = Minecraft.getInstance().level;
		boolean falls = hasWeather || world != null && world.getRainLevel(1) > 0;
		ShaderMotion motion = iris != null && followShaders ? ShaderMotion.current() : null;
		float weatherMode = motion != null && motion.weather() ? falls ? FrameUniforms.WEATHER_WHERE_FALLING : FrameUniforms.WEATHER_WHERE
			: falls && (!hasWeather || iris != null) ? FrameUniforms.WEATHER_ANYWHERE : FrameUniforms.WEATHER_EXACT;
		GpuBuffer frame = uniforms.upload(reprojection, history.current().viewProjection(),
			history.previousOrCurrent().viewProjection(), historyValid, main.width, main.height, weatherMode, projection);
		if (historyValid) {
			movedQuads.upload(Vectorius.motion(), history.current(), history.previousOrCurrent());
		}

		if (noMotion.ensure(GpuFormat.RGBA16_FLOAT, 1, 1)) {
			RenderSystem.getDevice().createCommandEncoder().clearColorTexture(noMotion.texture(), NOTHING);
		}
		GpuTextureView none = noMotion.view();
		CloudPass drawnClouds = prepareClouds(main);
		GpuTextureView opaque = iris != null ? iris.afterHand() : opaqueCaptured ? opaqueDepth.view() : depth;
		opaqueCaptured = false;
		// Only Iris has drawn the hand by now.
		HandPass drawnHand = handCaptured ? prepareHand(main, Vectorius.upscaler().jitter(), Vectorius.upscaler().previousJitter()) : null;

		GpuTextureView level = depth;
		if (drawnLods != null) {
			if (lodPass == null) {
				lodPass = new LodPass();
			}
			lods = lodPass.merge(drawnLods, lodClouds, Vectorius.upscaler().jitter().apply(history.current().viewProjection(), new Matrix4f()),
				camera.pos.y, depth, opaque, main);
			depth = lods.depth();
			opaque = lods.opaque();
		}
		frameDepth = depth;

		boolean fresh = previousColor.ensure(main.getColorTexture().getFormat(), main.width, main.height);
		GpuTextureView before = fresh ? color : previousColor.view();
		boolean paintedClouds = false;
		// Some mods paint them as well, in place of those of the game.
		boolean replacedClouds = !clouds.drawn() && Minecraft.getInstance().options.getCloudStatus() != CloudStatus.OFF;
		if (followClouds && (iris != null || replacedClouds)) {
			if (skyFlow == null) {
				skyFlow = new SkyFlow();
			}
			paintedClouds = skyFlow.update(history.current(), history.previousOrCurrent(), historyValid, depth, color);
		}

		drawVelocity(surface, depth, frame, iris, motion != null ? motion.translucent() : none, motion != null ? motion.opaque() : none, drawnClouds, drawnHand, main);
		if (paintedClouds) {
			skyFlow.drawVelocity(surface.view(), depth);
		}
		if (opaque != depth) {
			drawVelocity(behind, opaque, frame, iris, none, motion != null ? motion.opaque() : none, null, drawnHand, main);
			if (paintedClouds) {
				skyFlow.drawVelocity(behind.view(), opaque);
			}
		}
		velocity.ensure(GpuFormat.RG16_FLOAT, main.width, main.height);
		drawReactive(reactive, frame, depth, opaque, color, before, hasWeather && iris == null,
			weatherMode >= FrameUniforms.WEATHER_WHERE ? motion.translucent() : null, main);

		if (probes != null) {
			if (!fresh) {
				GpuTextureView seen = depth;
				GpuTextureView seenOpaque = opaque;
				GpuBuffer everywhere = probes.reactive.uniforms().upload(reprojection, history.current().viewProjection(),
					history.previousOrCurrent().viewProjection(), historyValid, main.width, main.height, FrameUniforms.WEATHER_ANYWHERE, projection);
				probes.reactive.run(frame, velocity.view(), color, before, reactive.view(), currentWeatherView, previousWeatherView,
					target -> drawReactivePass(target, everywhere, seen, seenOpaque, color, before), main);
			}
			// Asked again because the vectors may be told to ignore it.
			ShaderMotion waving = iris != null ? ShaderMotion.current() : null;
			if (waving != null && waving.marks() != null) {
				probes.waving.run(frame, surface.view(), depth, waving, main);
			}
			MovedQuads moved = historyValid ? movedQuads : null;
			probes.surface.run(frame, surface.view(), depth, level, lods, moved, drawnClouds, drawnHand, main);
			if (opaque != depth) {
				probes.behind.run(frame, behind.view(), opaque, lods != null ? lods.levelOpaque() : opaque, null, moved, null, drawnHand, main);
				if (!fresh) {
					probes.translucency.run(frame, surface.view(), behind.view(), velocity.view(), depth, opaque, color, before);
				}
			}
			if (drawnHand != null) {
				probes.hand.run(drawnHand.uniforms, surface.view(), depth, depth, null, handQuads, null, null, main);
			}
		}
		RenderSystem.getDevice().createCommandEncoder()
			.copyTextureToTexture(main.getColorTexture(), previousColor.texture(), 0, 0, 0, 0, 0, main.width, main.height);
	}

	/** The vectors of what {@code depth} shows. */
	private void drawVelocity(Target target, GpuTextureView depth, GpuBuffer frame, @Nullable IrisDepth iris,
		GpuTextureView translucentMotion, GpuTextureView opaqueMotion,
		@Nullable CloudPass drawnClouds, @Nullable HandPass drawnHand, RenderTarget main) {
		target.ensure(GpuFormat.RG16_FLOAT, main.width, main.height);
		try (RenderPass pass = cameraPass.begin(target.view())) {
			pass.setUniform(FrameUniforms.NAME, frame);
			pass.setUniform("DepthSampler", followLods || lods == null ? depth : depth == lods.depth() ? lods.levelDepth() : lods.levelOpaque(), nearest());
			pass.setUniform("BeforeHandSampler", iris != null ? iris.beforeHand() : depth, nearest());
			pass.setUniform("AfterHandSampler", iris != null ? iris.afterHand() : depth, nearest());
			pass.setUniform("TranslucentMotionSampler", translucentMotion, nearest());
			pass.setUniform("OpaqueMotionSampler", opaqueMotion, nearest());
			pass.draw(3, 1, 0, 0);
		}
		if (drawnClouds != null && followClouds) {
			objectPassDepth.ensure(GpuFormat.D32_FLOAT, main.width, main.height);
			try (RenderPass pass = cloudPass.begin(target.view(), objectPassDepth.view())) {
				pass.setUniform(FrameUniforms.NAME, drawnClouds.uniforms);
				pass.setUniform("DepthSampler", depth, nearest());
				drawnClouds.clouds.draw(pass);
			}
		}
		if (lods != null && lods.clouds() && followClouds && followLods) {
			lodPass.drawClouds(target.view(), frame, depth, depth == lods.depth() ? lods.levelDepth() : lods.levelOpaque());
		}
		if (historyValid && objects && !movedQuads.isEmpty()) {
			objectPassDepth.ensure(GpuFormat.D32_FLOAT, main.width, main.height);
			try (RenderPass pass = objectPass.begin(target.view(), objectPassDepth.view())) {
				pass.setUniform(FrameUniforms.NAME, frame);
				pass.setUniform("DepthSampler", depth, nearest());
				movedQuads.draw(pass);
			}
		}
		if (drawnHand != null) {
			drawHand(objectPass, target, depth, drawnHand, main, objectPassDepth);
		}
	}

	private @Nullable CloudPass prepareClouds(RenderTarget main) {
		Vector3f toPrevious = historyValid ? clouds.toPrevious() : null;
		if (toPrevious == null) {
			return null;
		}
		if (cloudUniforms == null) {
			cloudUniforms = new FrameUniforms();
		}
		return new CloudPass(clouds, cloudUniforms.upload(reprojection, history.current().viewProjection(),
			new Matrix4f(history.previousOrCurrent().viewProjection()).translate(toPrevious), true, main.width, main.height, FrameUniforms.WEATHER_EXACT, projection));
	}

	/** Where the last frame is not to be trusted, whatever the vector says. */
	private void drawReactive(Target target, GpuBuffer frame, GpuTextureView depth, GpuTextureView opaque, GpuTextureView color, GpuTextureView before,
		boolean exactWeather, @Nullable GpuTextureView weatherWhere, RenderTarget main) {
		CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
		Target oldest = previousWeather;
		previousWeather = weatherOpacity;
		weatherOpacity = oldest;
		previousWeatherView = historyValid && currentWeatherView != null ? currentWeatherView : noMotion.view();
		boolean drawWeather = exactWeather || weatherWhere != null;
		if (drawWeather) {
			weatherOpacity.ensure(GpuFormat.R8_UNORM, main.width, main.height);
		}
		currentWeatherView = drawWeather ? weatherOpacity.view() : noMotion.view();
		target.ensure(GpuFormat.R8_UNORM, main.width, main.height);
		if (exactWeather) {
			encoder.clearColorTexture(weatherOpacity.texture(), NOTHING);
			objectPassDepth.ensure(GpuFormat.D32_FLOAT, main.width, main.height);
			// A depth test saves a fetch for every overlapping column of rain. The merged LOD depth is a color texture.
			boolean copy = lods == null && main.getDepthTexture().getFormat() == GpuFormat.D32_FLOAT;
			if (copy) {
				encoder.copyTextureToTexture(main.getDepthTexture(), objectPassDepth.texture(), 0, 0, 0, 0, 0, main.width, main.height);
			}
			try (RenderPass pass = (copy ? weatherOnDepth : weatherPass).begin(weatherOpacity.view(), objectPassDepth.view(), !copy)) {
				pass.setUniform(FrameUniforms.NAME, frame);
				if (!copy) {
					pass.setUniform("DepthSampler", depth, nearest());
				}
				weather.draw(pass);
			}
		}
		if (weatherWhere != null) {
			try (RenderPass pass = weatherWherePass.begin(weatherOpacity.view())) {
				pass.setUniform(FrameUniforms.NAME, frame);
				pass.setUniform("MotionSampler", weatherWhere, nearest());
				pass.draw(3, 1, 0, 0);
			}
		}
		if (historyValid && movedQuads.hasUnexplained()) {
			changed.ensure(GpuFormat.R8_UNORM, main.width, main.height);
			encoder.clearColorTexture(changed.texture(), NOTHING);
			objectPassDepth.ensure(GpuFormat.D32_FLOAT, main.width, main.height);
			try (RenderPass pass = changedPass.begin(changed.view(), objectPassDepth.view())) {
				pass.setUniform(FrameUniforms.NAME, frame);
				pass.setUniform("DepthSampler", depth, nearest());
				movedQuads.drawUnexplained(pass);
			}
		}
		drawReactivePass(target, frame, depth, opaque, color, before);
	}

	private void drawReactivePass(Target target, GpuBuffer frame, GpuTextureView depth, GpuTextureView opaque, GpuTextureView color, GpuTextureView before) {
		try (RenderPass pass = reactivePass.begin(velocity.view(), target.view())) {
			pass.setUniform(FrameUniforms.NAME, frame);
			pass.setUniform("SurfaceSampler", surface.view(), nearest());
			pass.setUniform("BehindSampler", (opaque != depth ? behind : surface).view(), nearest());
			pass.setUniform("DepthSampler", depth, nearest());
			pass.setUniform("OpaqueDepthSampler", opaque, nearest());
			pass.setUniform("ColorSampler", color, nearest());
			pass.setUniform("PreviousColorSampler", before, linear());
			pass.setUniform("WeatherSampler", currentWeatherView, nearest());
			pass.setUniform("PreviousWeatherSampler", previousWeatherView, nearest());
			pass.setUniform("ChangedSampler", historyValid && movedQuads.hasUnexplained() ? changed.view() : noMotion.view(), nearest());
			pass.draw(3, 1, 0, 0);
		}
	}

	/** Once the game has drawn the hand over a cleared depth, if Iris had not drawn it already. */
	public void afterHand(Matrix4fc handProjection, CameraRenderState camera, GpuTextureView depth, RenderTarget main) {
		if (!enabled || uniforms == null || velocity.view() == null) {
			return;
		}
		// The upscaler is done by now, and the hand is drawn on top of its picture.
		boolean onTop = Vectorius.upscaler().isDrawing();
		Target motion = Vectorius.frames().handMotion();
		// With generation, sharing depth between two sizes would recreate both textures every frame.
		boolean separate = onTop && !handCaptured && (main.width != velocity.view().getWidth(0) || main.height != velocity.view().getHeight(0));
		if (!separate || motion == null && !Vectorius.frames().isRunning()) {
			handPassDepth.close();
		}
		boolean needed = !onTop || motion != null;
		if (!handCaptured && needed) {
			hand.set(handProjection).mul(camera.viewRotationMatrix);
			HandPass drawn = prepareHand(main, onTop ? Jitter.NONE : Vectorius.upscaler().jitter(), onTop ? Jitter.NONE : Vectorius.upscaler().previousJitter());
			if (drawn != null && motion != null) {
				drawHand(handMotionPass, motion, depth, drawn, main, separate ? handPassDepth : objectPassDepth);
				Vectorius.frames().handDrawn();
			}
			if (drawn != null && !onTop) {
				drawHand(objectPass, velocity, depth, drawn, main, objectPassDepth);
				hideReactive(depth, drawn);
				if (probes != null) {
					probes.hand.run(drawn.uniforms, velocity.view(), depth, depth, null, handQuads, null, null, main);
				}
			}
		}
		previousHand.set(hand);
		handWasCaptured = historyValid && (handCaptured || needed);
		handCaptured = false;

		if (debug) {
			try (RenderPass pass = debugPass.begin(main.getColorTextureView())) {
				pass.setUniform(FrameUniforms.NAME, uniforms.current());
				pass.setUniform("VelocitySampler", velocity.view(), nearest());
				pass.setUniform("ReactiveSampler", reactive.view(), nearest());
				pass.draw(3, 1, 0, 0);
			}
		}
	}

	private @Nullable HandPass prepareHand(RenderTarget main, Jitter jitter, Jitter before) {
		if (!historyValid || !handWasCaptured || !objects) {
			return null;
		}
		handQuads.upload(Vectorius.handMotion(), null, null);
		if (handQuads.isEmpty() && !handQuads.hasNew()) {
			return null;
		}
		if (handUniforms == null) {
			handUniforms = new FrameUniforms();
			newHandUniforms = new FrameUniforms();
		}
		Matrix4f toPrevious = new Matrix4f(previousHand).mul(new Matrix4f(hand).invert());
		return new HandPass(handQuads,
			handUniforms.upload(toPrevious, hand, previousHand, true, main.width, main.height, FrameUniforms.WEATHER_EXACT, projection, jitter, before),
			newHandUniforms.upload(new Matrix4f(), hand, hand, true, main.width, main.height, FrameUniforms.WEATHER_EXACT, projection, jitter, before));
	}

	private void drawHand(MovedQuadsPass how, Target target, GpuTextureView depth, HandPass drawn, RenderTarget main, Target scratch) {
		scratch.ensure(GpuFormat.D32_FLOAT, main.width, main.height);
		try (RenderPass pass = how.begin(target.view(), scratch.view())) {
			pass.setUniform("DepthSampler", depth, nearest());
			if (!handQuads.isEmpty()) {
				pass.setUniform(FrameUniforms.NAME, drawn.uniforms);
				handQuads.draw(pass);
			}
			if (handQuads.hasNew()) {
				pass.setUniform(FrameUniforms.NAME, drawn.fresh);
				handQuads.drawNew(pass);
			}
		}
	}

	private void hideReactive(GpuTextureView depth, HandPass drawn) {
		try (RenderPass pass = notReactivePass.begin(reactive.view(), objectPassDepth.view())) {
			pass.setUniform(FrameUniforms.NAME, drawn.uniforms);
			pass.setUniform("DepthSampler", depth, nearest());
			if (!handQuads.isEmpty()) {
				handQuads.draw(pass);
			}
			if (handQuads.hasNew()) {
				handQuads.drawNew(pass);
			}
		}
	}

	public void reset() {
		if (skyFlow != null) {
			skyFlow.reset();
		}
		currentWeatherView = null;
		history.reset();
		handCaptured = false;
		handWasCaptured = false;
		historyValid = false;
	}

	public @Nullable GpuTextureView velocityView() {
		return velocity.view();
	}

	public @Nullable GpuTextureView reactiveView() {
		return reactive.view();
	}

	/** What the vectors were made from: the level with all that is beyond it. Only until the hand is drawn; null if there are no vectors. */
	public @Nullable GpuTextureView frameDepth() {
		return frameDepth;
	}

	/** How the camera moved, without what the upscaler moved it by. */
	public Matrix4fc currentToPrevious() {
		return reprojection;
	}

	public boolean isHistoryValid() {
		return historyValid;
	}

	/** Turns every pass off, to tell our problems from the ones the game already had. */
	public void setEnabled(boolean enabled) {
		this.enabled = enabled;
		reset();
	}

	/** Test hook: leaves moving objects with the vector of the scenery behind them. */
	public void setObjects(boolean objects) {
		this.objects = objects;
	}

	/** Test hook: leaves clouds with the vector of something that does not drift. */
	public void setClouds(boolean clouds) {
		this.followClouds = clouds;
	}

	/** Of the last frame, without what the upscaler moved it by. */
	public @Nullable CameraFrame camera() {
		return history.current();
	}

	/** Where the clouds of the shader pack seem to be; null without a pack. */
	public @Nullable CloudSheet paintedClouds() {
		return skyFlow == null || !followClouds ? null : skyFlow.sheet();
	}

	/** Test hook: what is beyond the level counts as sky. */
	public void setLods(boolean follow) {
		followLods = follow;
	}

	/** Test hook: leaves what a shader pack waves with the vector of something still. */
	public void setShaderMotion(boolean shaders) {
		this.followShaders = shaders;
	}

	public void setDebug(boolean debug) {
		this.debug = debug;
	}

	public boolean isDebug() {
		return debug;
	}

	/** Test hook: compares the vectors with the real previous frame. */
	public void setProbes(@Nullable Probes probes) {
		this.probes = probes;
	}

	/** The game ends. */
	public void close() {
		historyValid = false;
		for (Target target : new Target[] {surface, behind, velocity, opaqueDepth, previousColor, reactive, changed, weatherOpacity, previousWeather, noMotion, objectPassDepth, handPassDepth}) {
			target.close();
		}
		movedQuads.close();
		handQuads.close();
		if (skyFlow != null) {
			skyFlow.close();
			skyFlow = null;
		}
		if (lodPass != null) {
			lodPass.close();
			lodPass = null;
		}
		for (FrameUniforms one : new FrameUniforms[] {uniforms, cloudUniforms, handUniforms, newHandUniforms}) {
			if (one != null) {
				one.close();
			}
		}
		uniforms = cloudUniforms = handUniforms = newHandUniforms = null;
	}
}
