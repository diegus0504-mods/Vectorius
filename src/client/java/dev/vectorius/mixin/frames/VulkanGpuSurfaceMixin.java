/*
 * Copyright (c) 2026 diegus0504
 *
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at https://mozilla.org/MPL/2.0/.
 */

package dev.vectorius.mixin.frames;

import com.mojang.renderpearl.api.device.GpuSurface;
import com.mojang.renderpearl.api.device.SurfaceException;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.api.CommandEncoderBackend;
import com.mojang.renderpearl.backend.vulkan.VulkanCommandEncoder;
import com.mojang.renderpearl.backend.vulkan.VulkanDevice;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuSurface;
import dev.vectorius.Vectorius;
import dev.vectorius.frames.FrameGeneration;
import it.unimi.dsi.fastutil.longs.LongList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While there are pictures to show between frames, another thread shows them all. */
@Mixin(VulkanGpuSurface.class)
abstract class VulkanGpuSurfaceMixin {
	@Shadow
	@Final
	private VulkanDevice device;

	@Shadow
	@Final
	private long surface;

	@Shadow
	@Final
	private int swapchainImageFormat;

	@Shadow
	private long swapchain;

	@Shadow
	private int swapchainWidth;

	@Shadow
	private int swapchainHeight;

	@Shadow
	@Final
	private LongList swapchainImages;

	@Shadow
	private SurfaceException eatenException;

	@Shadow
	private boolean swapchainSuboptimal;

	@Shadow
	private boolean swapchainOutOfDate;

	@Unique
	private boolean vectorius$taken;

	@Unique
	private boolean vectorius$vsync;

	@Unique
	private long vectorius$window;

	@Shadow
	protected abstract void destroySwapchain();

	@Inject(method = "<init>", at = @At("RETURN"))
	private void vectorius$opened(VulkanDevice device, long window, CallbackInfo ci) {
		vectorius$window = window;
		Vectorius.frames().opened(device, surface);
	}

	@Inject(method = "configure", at = @At("HEAD"), cancellable = true)
	private void vectorius$configure(GpuSurface.Configuration config, CallbackInfo ci) {
		destroySwapchain();
		vectorius$vsync = config.presentMode() == GpuSurface.PresentMode.FIFO;
		if (Vectorius.frames().configure(device, vectorius$window, config.width(), config.height(), vectorius$vsync)) {
			swapchainWidth = config.width();
			swapchainHeight = config.height();
			swapchainSuboptimal = false;
			swapchainOutOfDate = false;
			ci.cancel();
		}
	}

	@Inject(method = "acquireNextTexture", at = @At("HEAD"), cancellable = true)
	private void vectorius$acquire(CallbackInfo ci) throws SurfaceException {
		vectorius$taken = false;
		if (eatenException != null || swapchainOutOfDate) {
			return;
		}
		FrameGeneration.Taken taken = Vectorius.frames().take(device, surface, swapchain, swapchainImages, swapchainImageFormat, swapchainWidth, swapchainHeight, vectorius$vsync);
		if (taken == FrameGeneration.Taken.OUTDATED) {
			swapchainSuboptimal = true;
			swapchainOutOfDate = true;
			throw new SurfaceException("Swapchain out of date");
		}
		if (taken == FrameGeneration.Taken.YES) {
			vectorius$taken = true;
			ci.cancel();
		}
	}

	@Inject(method = "blitFromTexture", at = @At("HEAD"), cancellable = true)
	private void vectorius$blit(CommandEncoderBackend encoder, GpuTextureView picture, CallbackInfo ci) {
		if (vectorius$taken) {
			Vectorius.frames().record((VulkanCommandEncoder) encoder, picture);
			ci.cancel();
		}
	}

	@Inject(method = "present", at = @At("HEAD"), cancellable = true)
	private void vectorius$present(CallbackInfo ci) {
		if (vectorius$taken) {
			vectorius$taken = false;
			Vectorius.latency().beforePresent();
			Vectorius.frames().hand();
			Vectorius.latency().afterPresent();
			ci.cancel();
		}
	}

	@Inject(method = "destroySwapchain", at = @At("HEAD"))
	private void vectorius$destroy(CallbackInfo ci) {
		Vectorius.frames().release();
	}
}
