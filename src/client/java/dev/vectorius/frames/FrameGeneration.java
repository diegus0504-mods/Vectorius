/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.frames;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import dev.vectorius.Vectorius;
import dev.vectorius.latency.VendorPacer;
import dev.vectorius.mixin.upscale.RenderTargetAccessor;
import dev.vectorius.render.Target;
import dev.vectorius.upscale.GpuTimer;
import dev.vectorius.upscale.Retry;
import dev.vectorius.upscale.Scalers;
import it.unimi.dsi.fastutil.longs.LongList;
import net.minecraft.client.Minecraft;
import org.jspecify.annotations.Nullable;
import org.lwjgl.sdl.SDLProperties;
import org.lwjgl.sdl.SDLVideo;
import org.lwjgl.sdl.SDL_DisplayMode;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkDevice;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;

/** Shows another picture between every two frames of the game. */
public final class FrameGeneration {
	private static final Logger LOG = LoggerFactory.getLogger("Vectorius");

	/** Whether the pictures of a frame are shown from here. */
	public enum Taken {
		YES, NO,
		/** The window has changed, and the game has to notice. */
		OUTDATED
	}

	private static final double LONGEST_FRAME = 100e6;
	private static final double SMOOTH = 0.02;
	private static final long SCREEN_CHECK = 1_000_000_000;

	private @Nullable FrameMotion motion;
	private @Nullable Generator generator;
	private FrameMethod created = FrameMethod.OFF;
	private @Nullable Display display;
	/** Of the frame being drawn. */
	private @Nullable Target middle;
	private final GpuTimer motionTimer = new GpuTimer();
	private final GpuTimer timer = new GpuTimer();
	private boolean drawing;
	private boolean onlyDrawing;
	private boolean always;
	private boolean onlyGenerated;
	/** The game alone shows all that the screen can. */
	private boolean enough;
	/** The usual time between two frames of the game, in nanoseconds. */
	private double frameTime;
	private long lastFrame;
	private float refresh;
	private long screenSeen;
	private boolean window;
	private boolean supported;
	private boolean broken;
	private boolean xessBroken;
	private final Retry retry = new Retry();

	/** Whether the window can show them, by one way or another. Not while the game draws with OpenGL or shows its frames through DXGI. */
	public boolean isAvailable() {
		return canPresent() || window && !xessBroken && Generators.libraries(FrameMethod.XESS).stream().allMatch(Scalers::canUse);
	}

	private boolean canPresent() {
		return supported && !broken;
	}

	/** Until it has nothing left to do. */
	public static void waitForCard(VkDevice device) {
		synchronized (Presenter.QUEUE) {
			VK10.vkDeviceWaitIdle(device);
		}
	}

	/** Whether they are being shown now. */
	public boolean isRunning() {
		return display != null;
	}

	/** Test hook: draws the pictures, but nobody gets to see them. */
	public void setOnlyDrawing(boolean onlyDrawing) {
		this.onlyDrawing = onlyDrawing;
	}

	/** Test hook: XeSS shows its pictures without the frames of the game. */
	public void setOnlyGenerated(boolean onlyGenerated) {
		this.onlyGenerated = onlyGenerated;
	}

	/** Test hook: goes on even if the game is faster than the screen. */
	public void setAlways(boolean always) {
		this.always = always;
	}

	/** Whether there is nothing to gain now, as the game is faster than the screen. */
	public boolean isEnough() {
		return display != null && enough;
	}

	/** Of the screen the window is in, in Hz, or 0 if it is not known. */
	public float refresh() {
		return refresh;
	}

	private static float readRefresh() {
		SDL_DisplayMode mode = SDLVideo.SDL_GetCurrentDisplayMode(SDLVideo.SDL_GetDisplayForWindow(Minecraft.getInstance().getWindow().handle()));
		return mode == null ? 0 : mode.refresh_rate();
	}

	/** With some margin, as making the pictures takes some of the frames away. */
	private void compareWithScreen() {
		long now = System.nanoTime();
		double took = Math.min(now - lastFrame, LONGEST_FRAME);
		lastFrame = now;
		frameTime += (took - frameTime) * SMOOTH;
		if (now - screenSeen > SCREEN_CHECK) {
			screenSeen = now;
			refresh = readRefresh();
		}
		if (refresh <= 0 || always) {
			enough = false;
			return;
		}
		double ratio = 1e9 / frameTime / refresh;
		enough = enough ? ratio > 0.92 : ratio >= 0.99;
	}

	public void setMeasuring(boolean measuring) {
		motionTimer.setOn(measuring);
		timer.setOn(measuring);
	}

	/** What making a picture takes the card, in milliseconds, or 0 if it is not known. Drawing the interface once more is not in it. */
	public double cost() {
		return motionTimer.milliseconds() + timer.milliseconds();
	}

	/** Pictures shown since it was turned on, those of the game included. */
	public long shown() {
		Display now = display;
		return now == null ? 0 : now.shown();
	}

	/** The usual time that a frame waits, once the card is done with it, for the picture in between to be shown first. */
	public double delay() {
		Display now = display;
		return now == null ? 0 : now.delay();
	}

	/** Who makes the pictures now. */
	public String methodName() {
		return display instanceof XessDisplay ? "XeSS" : generator == null ? "-" : generator.name();
	}

	/** After the level, once the main target has the size of the screen again. */
	public void afterLevel(RenderTarget main, float far) {
		if (display != null) {
			compareWithScreen();
		}
		if (!onlyDrawing && display == null) {
			stopDrawing();
			return;
		}
		if ((enough || Minecraft.getInstance().isPaused()) && !onlyDrawing) {
			// It may be needed again soon, so it stays.
			if (motion != null) {
				motion.reset();
			}
			return;
		}
		if (motion == null) {
			motion = new FrameMotion();
		}
		motionTimer.begin();
		motion.begin(Vectorius.renderer(), main.width, main.height, Vectorius.upscaler().jitter(), far, !(display instanceof XessDisplay));
		motionTimer.end();
	}

	/** Where the vectors of the hand go, if they are needed. */
	public @Nullable Target handMotion() {
		return motion == null ? null : motion.forHand();
	}

	public void handDrawn() {
		motion.handDrawn();
	}

	/** Once there is only the interface left to draw. */
	public void beforeInterface(RenderTarget main) {
		middle = null;
		drawing = motion != null && motion.finish();
		if (drawing) {
			if (display instanceof XessDisplay xess && !onlyDrawing) {
				xess.take(main, motion);
				return;
			}
			choose();
			timer.begin();
			try {
				middle = generator.draw(main, motion);
			} catch (RuntimeException e) {
				if (generator instanceof Interpolator) {
					throw e;
				}
				LOG.error("{} failed, going on without it", generator.name(), e);
				retry.failed(System.nanoTime());
				replace(new Interpolator());
			}
			timer.end();
		}
	}

	private void choose() {
		FrameMethod wanted = Vectorius.upscaler().settings().frames;
		if (wanted == FrameMethod.OFF) {
			wanted = FrameMethod.BUILT_IN;
		}
		if (created != wanted) {
			retry.reset();
		}
		if (generator == null || created != wanted || retry.isDue(System.nanoTime())) {
			created = wanted;
			replace(Generators.create(wanted));
		}
	}

	/** After a file arrived that may be the one it needed. */
	public void startOver() {
		created = FrameMethod.OFF;
		xessBroken = false;
	}

	private void replace(Generator next) {
		if (generator != null) {
			generator.close();
		}
		generator = next;
		LOG.info("Making pictures between frames with {}", next.name());
	}

	/** Has something drawn on the picture in between, too. Does nothing if there is none. */
	public void onMiddle(RenderTarget main, Runnable drawing) {
		if (middle == null) {
			return;
		}
		RenderTargetAccessor fields = (RenderTargetAccessor) main;
		GpuTexture color = main.getColorTexture();
		GpuTextureView view = main.getColorTextureView();
		fields.vectorius$setColor(middle.texture());
		fields.vectorius$setColorView(middle.view());
		try {
			drawing.run();
		} finally {
			fields.vectorius$setColor(color);
			fields.vectorius$setColorView(view);
		}
	}

	public boolean hasMiddle() {
		return middle != null;
	}

	/** Whether there is a picture before the last frame, whoever makes it. */
	public boolean isDrawing() {
		return drawing;
	}

	/** The game has a window that shows its frames through Vulkan. */
	public void opened(VulkanDevice device, long surface) {
		window = true;
		supported = Presenter.isSupported(device, surface);
	}

	/** Nobody but XeSS shows the pictures it makes. */
	private boolean wantsXess() {
		return Vectorius.upscaler().settings().frames == FrameMethod.XESS && !xessBroken
			&& (display instanceof XessDisplay || Generators.status(FrameMethod.XESS) == Scalers.Status.WORKS);
	}

	/**
	 * The game is about to make a swapchain, and has none.
	 *
	 * @param window the one of SDL
	 * @return whether it does not need to, as something else shows its frames
	 */
	public boolean configure(VulkanDevice device, long window, int width, int height, boolean vsync) {
		if (!wantsXess()) {
			return false;
		}
		try {
			long handle = SDLProperties.SDL_GetPointerProperty(SDLVideo.SDL_GetWindowProperties(window), SDLVideo.SDL_PROP_WINDOW_WIN32_HWND_POINTER, 0);
			display = new XessDisplay(device, handle, width, height, vsync, onlyGenerated);
			LOG.info("Showing pictures between frames with XeSS");
			return true;
		} catch (IOException | LinkageError | RuntimeException e) {
			LOG.error("XeSS could not show the frames", e);
			xessBroken = true;
			return false;
		}
	}

	/** Whether frames are read and shown when XeSS says, or null if it has no say. */
	public @Nullable VendorPacer latency() {
		return display instanceof XessDisplay xess ? xess.latency() : null;
	}

	/** At the beginning of a frame. */
	public Taken take(VulkanDevice device, long surface, long swapchain, LongList images, int format, int width, int height, boolean vsync) {
		if (display != null && (display.failure() != null || display.isOutdated())) {
			Throwable failure = display.failure();
			boolean xess = display instanceof XessDisplay;
			release();
			if (failure == null) {
				return Taken.OUTDATED;
			}
			LOG.error("No more pictures between frames", failure);
			if (xess) {
				xessBroken = true;
			} else {
				broken = true;
			}
			return Taken.OUTDATED;
		}
		boolean xess = display instanceof XessDisplay;
		if (xess != wantsXess()) {
			release();
			return Taken.OUTDATED;
		}
		if (xess) {
			return Taken.YES;
		}
		if (Vectorius.upscaler().settings().frames == FrameMethod.OFF || !canPresent()) {
			return release() ? Taken.NO : Taken.OUTDATED;
		}
		if (display == null) {
			try {
				float hz = refresh > 0 ? refresh : readRefresh();
				long refreshNanos = hz > 0 ? Math.round(1e9 / hz) : 0;
				display = new Presenter(new Presenter.Surface(device, surface, swapchain, images.toLongArray(), format, width, height, vsync, refreshNanos));
			} catch (RuntimeException e) {
				LOG.error("Could not show pictures between frames", e);
				broken = true;
				return Taken.NO;
			}
			LOG.info("Showing pictures between frames");
		}
		return Taken.YES;
	}

	public void record(VulkanCommandEncoder encoder, GpuTextureView picture) {
		display.record(encoder, middle == null ? null : middle.view(), picture);
	}

	/** The card has the frame. */
	public void hand() {
		display.hand();
	}

	/** Before the game reads the mouse for the next frame. */
	public void waitForRoom() {
		if (display != null) {
			display.waitForTurn();
		}
	}

	/**
	 * The game shows its frames by itself again, or the window is about to change.
	 *
	 * @return whether it can go on with the swapchain it has
	 */
	public boolean release() {
		Display old = display;
		display = null;
		return old == null || old.stop();
	}

	/** The game ends. */
	public void close() {
		stopDrawing();
		motionTimer.close();
		timer.close();
	}

	private void stopDrawing() {
		drawing = false;
		middle = null;
		if (motion != null) {
			motion.close();
			motion = null;
		}
		if (generator != null) {
			generator.close();
			generator = null;
		}
	}

	/** For the tests. */
	public void listen(@Nullable Listener listener) {
		if (display instanceof Presenter now) {
			now.listener = listener;
		}
	}

	/** Told about every picture right after it was shown, in the time of {@link System#nanoTime}. */
	public interface Listener {
		void shown(boolean generated, long ready, long time);
	}
}
