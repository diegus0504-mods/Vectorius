/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.latency;

import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import dev.vectorius.Vectorius;
import dev.vectorius.upscale.VulkanScaler;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.vulkan.VkSwapchainCreateInfoKHR;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * When the card is the slow one, the game hurries to read the mouse for frames that then wait in line. Here it waits
 * first and reads the mouse after, so that the frames are as many and show something newer.
 */
public final class LowLatency {
	private static final Logger LOG = LoggerFactory.getLogger("Vectorius");
	/** Longer than this is no pacing but a game that was loading. */
	private static final long LONGEST_WAIT = 60_000_000;
	private static final long INTERRUPTION = 500_000_000;
	private static final double SMOOTH = 0.05;

	/** Told about every frame, in the time of {@link System#nanoTime}. */
	public interface Listener {
		void done(long frame, long begin, long submitted, long done);
	}

	/** For the tests. */
	public static volatile @Nullable Listener listener;

	private final Sleeper sleeper = new Sleeper();
	private final FrameClock clock = new FrameClock();
	private final RefreshClock refresh = new RefreshClock();
	private LatencyMode running = LatencyMode.OFF;
	private @Nullable FramePacer pacer;
	private @Nullable VendorPacer vendor;
	private boolean measuring;
	private boolean forced;
	private double milliseconds;
	private long frame;
	/** From reading the mouse until the frame was given to the card. */
	private boolean open;
	private long begun;

	/** The game ends. */
	public void close() {
		clock.close();
	}

	/** What {@link LatencyMode#AUTO} means now, or the same mode. */
	public static LatencyMode resolve(LatencyMode mode) {
		return mode != LatencyMode.AUTO ? mode : LatencyMode.BUILT_IN;
	}

	public static boolean isAvailable(LatencyMode mode) {
		VulkanDevice device = VulkanScaler.gameDevice();
		return switch (mode) {
			case ANTI_LAG -> device != null && AntiLag.isSupported(device.vkDevice());
			case REFLEX -> device != null && Reflex.isSupported(device.vkDevice());
			case OFF, AUTO, BUILT_IN, LATENCYFLEX, LATENCYFLEX2 -> true;
		};
	}

	/** What is working now, never {@link LatencyMode#AUTO}. */
	public LatencyMode running() {
		return running;
	}

	public void setMeasuring(boolean measuring) {
		this.measuring = measuring;
		milliseconds = 0;
	}

	/** The usual time from reading the mouse until the card is done with the picture, or 0 if it is not known yet. */
	public double milliseconds() {
		return milliseconds;
	}

	/** Whether the pictures between frames brought their own way, and no other works with them. */
	public boolean isForced() {
		return forced;
	}

	private void choose() {
		VendorPacer brought = Vectorius.frames().latency();
		if (brought != null) {
			if (vendor != brought) {
				if (vendor != null) {
					vendor.stop();
				}
				vendor = brought;
				pacer = null;
				forced = true;
				milliseconds = 0;
				LOG.info("Low latency: that of the pictures between frames");
			}
			return;
		}
		LatencyMode wanted = resolve(Vectorius.upscaler().settings().latency);
		if (!isAvailable(wanted)) {
			wanted = LatencyMode.OFF;
		}
		if (wanted == running && !forced) {
			return;
		}
		if (vendor != null) {
			vendor.stop();
		}
		forced = false;
		running = wanted;
		pacer = createPacer();
		VulkanDevice device = VulkanScaler.gameDevice();
		vendor = running == LatencyMode.ANTI_LAG ? new AntiLag(device.vkDevice()) : running == LatencyMode.REFLEX ? new Reflex(device.vkDevice()) : null;
		milliseconds = 0;
		LOG.info("Low latency: {}", running);
	}

	private @Nullable FramePacer createPacer() {
		return switch (running) {
			case BUILT_IN -> new SyncPacer(new SyncPacer.Sync() {
				@Override
				public boolean active() {
					return refresh.active() && !Vectorius.frames().isRunning();
				}

				@Override
				public long period() {
					return refresh.period();
				}

				@Override
				public long vblank() {
					return refresh.vblank();
				}
			});
			case LATENCYFLEX -> new LatencyFlex();
			case LATENCYFLEX2 -> new LatencyFlex2();
			default -> null;
		};
	}

	/** Swapchain acquire took this long and finished at {@code now}. */
	public void acquired(long waitNanos, long now) {
		if (open) {
			if (pacer != null) {
				pacer.acquired(waitNanos);
			}
			if (waitNanos > 400_000L && refresh.active()) {
				refresh.observeUnblock(now);
			}
		}
	}

	/** Right before the game reads the mouse and the keyboard. */
	public void beforeInput() {
		choose();
		Vectorius.frames().waitForRoom();
		clock.collect(this::finished);
		frame++;
		open = true;
		long now = System.nanoTime();
		if (pacer != null) {
			if (now - begun > INTERRUPTION) {
				pacer = createPacer();
			}
			long target = pacer.target(frame, now);
			if (target > now) {
				if (target - now > LONGEST_WAIT) {
					target = now + LONGEST_WAIT;
				}
				sleeper.until(target);
				pacer.begin(frame, target, target);
			} else {
				pacer.begin(frame, target, now);
			}
		} else if (vendor != null) {
			vendor.beforeInput(frame);
		}
		begun = System.nanoTime();
	}

	private void finished(long id, long begin, long submitted, long done) {
		if (pacer != null) {
			pacer.end(id, submitted, done);
		}
		double took = (done - begin) / 1e6;
		milliseconds = milliseconds == 0 ? took : milliseconds + (took - milliseconds) * SMOOTH;
		Listener told = listener;
		if (told != null) {
			told.done(id, begin, submitted, done);
		}
	}

	public void beforeRendering() {
		if (open && vendor != null) {
			vendor.beforeRendering(frame);
		}
	}

	public void beforeSubmit() {
		if (open && (pacer != null || measuring || listener != null)) {
			clock.submit(frame, begun);
		}
	}

	public void afterSubmit() {
		if (open && vendor != null) {
			vendor.submitted(frame);
		}
	}

	/** Only when the game shows its pictures through Vulkan. */
	public void beforePresent() {
		if (open && vendor != null) {
			vendor.beforePresent(frame);
		}
	}

	public void afterPresent() {
		if (open && vendor != null) {
			vendor.afterPresent(frame);
		}
	}

	/** While loading, the game draws more frames without reading the mouse again: those are nothing of this. */
	public void endFrame() {
		open = false;
	}

	public void creatingSwapchain(VkSwapchainCreateInfoKHR info, MemoryStack stack) {
		if (vendor instanceof Reflex) {
			Reflex.allow(info, stack);
		}
	}

	public void createdSwapchain(long swapchain) {
		if (vendor instanceof Reflex reflex) {
			reflex.created(swapchain);
		}
	}

	public void destroyingSwapchain() {
		if (vendor instanceof Reflex reflex) {
			reflex.destroyed();
		}
	}
}
